package com.assistant.domain.evaluation

import kotlinx.coroutines.CancellationException
import com.assistant.domain.learning.SkillIntake
import com.assistant.domain.common.DomainResult
import com.assistant.domain.interview.BehaviouralFramework
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.prompt.EvaluationPromptBuilder
import com.assistant.domain.prompt.PromptConstants
import com.assistant.domain.prompt.SpeechFactsContext
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import java.util.UUID

data class EvaluationRequest(
    val userAnswer: String,
    val turnId: String? = null,
    val recordingId: String? = null,
    val sessionId: String? = null,
    val questionOrPrompt: String? = null,
    val speechFacts: SpeechFactsContext? = null,
    val asrConfidenceLow: Boolean = false,
    /** When set (F7.2, ARCHITECTURE.md section 9), one dimension per framework element is added to the rubric. */
    val behaviouralFramework: BehaviouralFramework? = null
)

sealed interface EvaluationProgress {
    data object Starting : EvaluationProgress
    data class LoadingModel(val modelId: String) : EvaluationProgress
    data class Evaluating(val tokensGenerated: Int) : EvaluationProgress
    data object Validating : EvaluationProgress
    data class Retrying(val reason: String) : EvaluationProgress
    data class Completed(val record: AssessmentRecord) : EvaluationProgress
    /** [invalidOutput]: the model's output failed validation twice; nothing about the user is wrong. */
    data class Failed(val error: String, val invalidOutput: Boolean = false) : EvaluationProgress
}

/**
 * Executes communication evaluation pipeline (Call B) conforming to ARCHITECTURE.md section 7,
 * docs/SPEC.md F4, E4-E7, E15, and Hard Rules 4, 7, and 9.
 *
 * Characteristics:
 * - Streams token generation progress.
 * - Cancellable via coroutine cancellation.
 * - Constrained by strict JSON Schema / GBNF grammar.
 * - Retries once on validation failure with explicit error feedback to the model.
 * - Computes provenance and deterministic confidence according to E15.
 * - Strictly separates speech facts from model opinions.
 */
class EvaluateCommunicationUseCase(
    private val llmEngine: LlmEngine,
    private val coachingPackRepository: CoachingPackRepository,
    private val evaluationRepository: EvaluationRepository,
    private val modelRepository: ModelRepository,
    private val residencyManager: ModelResidencyManager? = null,
    private val skillIntake: SkillIntake? = null
) {

    private val samplingParams = Sampling(
        temperature = 0.2f,
        topP = 0.9f,
        topK = 40,
        repeatPenalty = 1.1f
    )

    fun execute(request: EvaluationRequest): Flow<EvaluationProgress> = flow {
        emit(EvaluationProgress.Starting)

        if (request.userAnswer.isBlank()) {
            emit(EvaluationProgress.Failed("User answer is empty"))
            return@flow
        }

        // 1. Resolve active coaching pack and rubric
        val activePack = coachingPackRepository.getActivePack().first()
            ?: BuiltInPacks.COMMUNICATION_MASTERY_PACK

        val baseRubric = activePack.rubrics.firstOrNull()
            ?: BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics.first()
        val rubric = BehaviouralFrameworkRubric.extend(baseRubric, request.behaviouralFramework)

        val allowedDimensionKeys = rubric.dimensions.map { it.key }
        val allowedExerciseIds = activePack.exercises.map { it.id }.ifEmpty {
            listOf("ex-pyramid-structure", "ex-concise-summary")
        }

        // 2. Generate JSON schema constraint
        val jsonSchema = EvaluationSchemaGenerator.generateJsonSchema(
            allowedDimensionKeys = allowedDimensionKeys,
            allowedExerciseIds = allowedExerciseIds
        )

        // 3. Resolve active chat model
        val installedChatModels = modelRepository.getInstalledModelsByRole(ModelRole.CHAT)
        val activeModel = installedChatModels.firstOrNull { it.status == ModelStatus.INSTALLED }
            ?: installedChatModels.firstOrNull()

        if (activeModel == null) {
            emit(EvaluationProgress.Failed("No installed chat model available for evaluation"))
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

        // 4. Build prompt
        val initialMessages = EvaluationPromptBuilder.buildCommunicationEvaluationPrompt(
            userAnswer = request.userAnswer,
            questionOrPrompt = request.questionOrPrompt,
            rubric = rubric,
            exercises = activePack.exercises,
            speechFacts = request.speechFacts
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
                residencyManager.withModel(activeModel) {
                    block()
                }
            } else {
                block()
            }
            accumulator.toString()
        }

        // 5. Attempt 1
        emit(EvaluationProgress.Evaluating(0))
        val rawOutput = try {
            executeCall(generationRequest) { _, tokenCount ->
                emit(EvaluationProgress.Evaluating(tokenCount))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(EvaluationProgress.Failed("Inference error: ${e.message}"))
            return@flow
        }

        emit(EvaluationProgress.Validating)
        val validationResult = EvaluationValidator.parseAndValidate(
            jsonString = rawOutput,
            userAnswer = request.userAnswer,
            allowedDimensionKeys = allowedDimensionKeys.toSet(),
            allowedExerciseIds = allowedExerciseIds.toSet()
        )

        val validatedReport = when (validationResult) {
            is EvaluationValidationResult.Valid -> validationResult.report
            is EvaluationValidationResult.Invalid -> {
                // Attempt 2 (Retry once on validation failure per Task 3)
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
                    executeCall(retryRequest) { _, tokenCount ->
                        emit(EvaluationProgress.Evaluating(tokenCount))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emit(EvaluationProgress.Failed("Retry inference error: ${e.message}"))
                    return@flow
                }

                emit(EvaluationProgress.Validating)
                val retryValidation = EvaluationValidator.parseAndValidate(
                    jsonString = retryOutput,
                    userAnswer = request.userAnswer,
                    allowedDimensionKeys = allowedDimensionKeys.toSet(),
                    allowedExerciseIds = allowedExerciseIds.toSet()
                )

                when (retryValidation) {
                    is EvaluationValidationResult.Valid -> retryValidation.report
                    is EvaluationValidationResult.Invalid -> {
                        val finalErrors = retryValidation.errors.joinToString("; ") { "${it.field}: ${it.message}" }
                        emit(EvaluationProgress.Failed("Evaluation failed validation after retry: $finalErrors", invalidOutput = true))
                        return@flow
                    }
                }
            }
        }

        // 6. Compute E15 confidence and build AssessmentRecord
        val words = request.userAnswer.split(Regex("[\\s\\p{Punct}]+")).filter { it.isNotBlank() }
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
            kind = AssessmentKind.COMMUNICATION,
            rubricId = rubric.id,
            rubricVersion = rubric.version,
            packId = activePack.id,
            packVersion = activePack.version,
            promptVersion = PromptConstants.PROMPT_VERSION_COMMUNICATION_EVAL,
            modelId = activeModel.id,
            samplingParameters = "{\"temperature\":0.2,\"top_p\":0.9,\"repeat_penalty\":1.1}",
            evidence = evidence,
            confidence = confidence,
            report = validatedReport,
            createdAtMs = System.currentTimeMillis()
        )

        // 7. Persist to database
        val saveResult = evaluationRepository.saveAssessment(
            record = assessmentRecord,
            recordingId = request.recordingId,
            sessionId = request.sessionId
        )

        if (saveResult is DomainResult.Failure) {
            emit(EvaluationProgress.Failed("Failed to store assessment: ${saveResult.message}"))
            return@flow
        }

        // Feed skills, review cards and recurring patterns (M10 Task 3a). A failure here never
        // loses the assessment, which is already stored.
        val sessionId = request.sessionId
        if (skillIntake != null && !sessionId.isNullOrBlank()) {
            try {
                skillIntake.record(assessmentRecord, sessionId, rubric.dimensions.associate { it.key to it.name })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Skills catch up from later assessments; the user still gets this feedback.
            }
        }

        emit(EvaluationProgress.Completed(assessmentRecord))
    }
}
