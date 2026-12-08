package com.assistant.domain.evaluation

import kotlinx.coroutines.CancellationException
import com.assistant.domain.learning.SkillIntake
import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.prompt.EvaluationPromptBuilder
import com.assistant.domain.prompt.PromptConstants
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.UUID

data class InterviewContentEvaluationRequest(
    val question: String,
    val answer: String,
    val pack: CoachingPack,
    val turnId: String? = null,
    val recordingId: String? = null,
    val sessionId: String? = null,
    val asrConfidenceLow: Boolean = false,
    /** The interview's topic, for topic-knowledge intake only; never sent to the model (P2.4). */
    val topic: String? = null
)

/**
 * Executes interview Call A (content evaluation) per ARCHITECTURE.md section 7, docs/SPEC.md
 * F7.8-F7.9, E4-E7, E15, and Hard Rules 4, 7, and 9.
 *
 * Deliberately separate from [EvaluateCommunicationUseCase] (Call B): this use case is given only
 * the question and answer text, never speech facts or delivery context, so a fluent but wrong
 * answer cannot be compensated by good delivery and vice versa (P4, F7.9). It reuses the same
 * [EvaluationReport] shape, [EvaluationValidator], and [EvaluationSchemaGenerator] as Call B since
 * the validation rules (verbatim evidence, band range, full dimension coverage, no psychological
 * language) apply identically regardless of which rubric is being scored.
 */
class EvaluateInterviewContentUseCase(
    private val llmEngine: LlmEngine,
    private val evaluationRepository: EvaluationRepository,
    private val modelRepository: ModelRepository,
    private val residencyManager: ModelResidencyManager? = null,
    private val skillIntake: SkillIntake? = null
) {

    private val samplingParams = Sampling(
        temperature = 0.1f,
        topP = 0.9f,
        topK = 40,
        repeatPenalty = 1.1f
    )

    fun execute(request: InterviewContentEvaluationRequest): Flow<EvaluationProgress> = flow {
        emit(EvaluationProgress.Starting)

        if (request.answer.isBlank()) {
            emit(EvaluationProgress.Failed("Answer is empty"))
            return@flow
        }

        val rubric = request.pack.rubrics.firstOrNull()
        if (rubric == null) {
            emit(EvaluationProgress.Failed("Pack '${request.pack.id}' has no content rubric"))
            return@flow
        }

        val allowedDimensionKeys = rubric.dimensions.map { it.key }
        val allowedExerciseIds = request.pack.exercises.map { it.id }
        if (allowedExerciseIds.isEmpty()) {
            emit(EvaluationProgress.Failed("Pack '${request.pack.id}' has no exercises to recommend"))
            return@flow
        }

        val jsonSchema = EvaluationSchemaGenerator.generateJsonSchema(
            allowedDimensionKeys = allowedDimensionKeys,
            allowedExerciseIds = allowedExerciseIds
        )

        val installedChatModels = modelRepository.getInstalledModelsByRole(ModelRole.CHAT)
        val activeModel = installedChatModels.firstOrNull { it.status == ModelStatus.INSTALLED }
            ?: installedChatModels.firstOrNull()

        if (activeModel == null) {
            emit(EvaluationProgress.Failed("No installed chat model available for content evaluation"))
            return@flow
        }

        emit(EvaluationProgress.LoadingModel(activeModel.id))

        if (residencyManager == null) {
            val currentState = llmEngine.state.value
            val isReadyForModel = (currentState is com.assistant.domain.llm.EngineState.Ready && currentState.modelId == activeModel.id) ||
                (currentState is com.assistant.domain.llm.EngineState.Generating && currentState.modelId == activeModel.id)
            if (!isReadyForModel) {
                val loadRes = llmEngine.load(activeModel)
                if (loadRes !is com.assistant.domain.llm.LoadResult.Success) {
                    val err = (loadRes as? com.assistant.domain.llm.LoadResult.Failed)?.reason ?: "Unknown load error"
                    emit(EvaluationProgress.Failed("Failed to load model ${activeModel.id}: $err"))
                    return@flow
                }
            }
        }

        val initialMessages = EvaluationPromptBuilder.buildContentEvaluationPrompt(
            question = request.question,
            answer = request.answer,
            rubric = rubric,
            exercises = request.pack.exercises
        )

        val generationRequest = GenerationRequest(
            messages = initialMessages,
            sampling = samplingParams,
            maxTokens = 1536,
            jsonSchema = jsonSchema
        )

        val executeCall: suspend (GenerationRequest, onToken: suspend (String, Int) -> Unit) -> String = { genReq, onToken ->
            val accumulator = StringBuilder()
            var tokenCount = 0
            val block: suspend () -> Unit = {
                llmEngine.generate(genReq).collect { token ->
                    accumulator.append(token.text)
                    tokenCount++
                    onToken(token.text, tokenCount)
                }
            }
            if (residencyManager != null) {
                residencyManager.withModel(activeModel) { block() }
            } else {
                block()
            }
            accumulator.toString()
        }

        emit(EvaluationProgress.Evaluating(0))
        val rawOutput = try {
            executeCall(generationRequest) { _, tokenCount -> emit(EvaluationProgress.Evaluating(tokenCount)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(EvaluationProgress.Failed("Inference error: ${e.message}"))
            return@flow
        }

        emit(EvaluationProgress.Validating)
        val validationResult = EvaluationValidator.parseAndValidate(
            jsonString = rawOutput,
            userAnswer = request.answer,
            allowedDimensionKeys = allowedDimensionKeys.toSet(),
            allowedExerciseIds = allowedExerciseIds.toSet()
        )

        val validatedReport = when (validationResult) {
            is EvaluationValidationResult.Valid -> validationResult.report
            is EvaluationValidationResult.Invalid -> {
                val errorDetails = validationResult.errors.joinToString("; ") { "${it.field}: ${it.message}" }
                emit(EvaluationProgress.Retrying(errorDetails))

                val retryMessages = EvaluationPromptBuilder.buildRetryPrompt(
                    originalMessages = initialMessages,
                    previousOutput = rawOutput,
                    validationErrors = errorDetails
                )
                val retryRequest = GenerationRequest(
                    messages = retryMessages,
                    sampling = samplingParams,
                    maxTokens = 1536,
                    jsonSchema = jsonSchema
                )

                val retryOutput = try {
                    executeCall(retryRequest) { _, tokenCount -> emit(EvaluationProgress.Evaluating(tokenCount)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emit(EvaluationProgress.Failed("Retry inference error: ${e.message}"))
                    return@flow
                }

                emit(EvaluationProgress.Validating)
                val retryValidation = EvaluationValidator.parseAndValidate(
                    jsonString = retryOutput,
                    userAnswer = request.answer,
                    allowedDimensionKeys = allowedDimensionKeys.toSet(),
                    allowedExerciseIds = allowedExerciseIds.toSet()
                )

                when (retryValidation) {
                    is EvaluationValidationResult.Valid -> retryValidation.report
                    is EvaluationValidationResult.Invalid -> {
                        val finalErrors = retryValidation.errors.joinToString("; ") { "${it.field}: ${it.message}" }
                        emit(EvaluationProgress.Failed("Content evaluation failed validation after retry: $finalErrors", invalidOutput = true))
                        return@flow
                    }
                }
            }
        }

        val words = request.answer.split(Regex("[\\s\\p{Punct}]+")).filter { it.isNotBlank() }
        val confidence = computeAssessmentConfidence(
            answerWordCount = words.size,
            asrConfidenceLow = request.asrConfidenceLow,
            notAssessableCount = validatedReport.notAssessable.size,
            totalDimensionsCount = allowedDimensionKeys.size
        )

        val evidence = EvaluationValidator.extractAllEvidence(validatedReport)

        val assessmentRecord = AssessmentRecord(
            id = UUID.randomUUID().toString(),
            turnId = request.turnId ?: "",
            kind = AssessmentKind.CONTENT,
            rubricId = rubric.id,
            rubricVersion = rubric.version,
            packId = request.pack.id,
            packVersion = request.pack.version,
            promptVersion = PromptConstants.PROMPT_VERSION_INTERVIEW_CONTENT_EVAL,
            modelId = activeModel.id,
            samplingParameters = "{\"temperature\":0.1,\"top_p\":0.9,\"repeat_penalty\":1.1}",
            evidence = evidence,
            confidence = confidence,
            report = validatedReport,
            createdAtMs = System.currentTimeMillis()
        )

        val saveResult = evaluationRepository.saveAssessment(
            record = assessmentRecord,
            recordingId = request.recordingId,
            sessionId = request.sessionId
        )

        if (saveResult is DomainResult.Failure) {
            emit(EvaluationProgress.Failed("Failed to store content assessment: ${saveResult.message}"))
            return@flow
        }

        // Feed skills, review cards and recurring patterns (M10 Task 3a). A failure here never
        // loses the assessment, which is already stored.
        val sessionId = request.sessionId
        if (skillIntake != null && !sessionId.isNullOrBlank()) {
            try {
                skillIntake.record(assessmentRecord, sessionId, rubric.dimensions.associate { it.key to it.name }, request.topic)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Skills catch up from later assessments; the user still gets this feedback.
            }
        }

        emit(EvaluationProgress.Completed(assessmentRecord))
    }
}
