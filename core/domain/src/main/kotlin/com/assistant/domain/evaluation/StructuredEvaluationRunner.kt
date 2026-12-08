package com.assistant.domain.evaluation

import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.prompt.EvaluationPromptBuilder
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.activeChatModel
import com.assistant.domain.residency.loadIfNotReady
import com.assistant.domain.residency.runWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.FlowCollector
import java.util.UUID

/**
 * The steps every rubric evaluation shares (PRAGMA_FINDINGS S1): choose the chat model, generate
 * under a JSON schema, validate, retry once with the errors, compute E15 confidence, build and
 * save the [AssessmentRecord], then feed skills. The use cases decide only what differs: rubric,
 * pack, prompt and sampling. A change to retries, cancellation or confidence is made here once.
 */
internal class StructuredEvaluationRunner(
    private val llmEngine: LlmEngine,
    private val evaluationRepository: EvaluationRepository,
    private val modelRepository: ModelRepository,
    private val residencyManager: ModelResidencyManager?,
    private val skillIntake: AssessmentListener?
) {

    /** What one evaluation scores and how; built by the calling use case. */
    class Spec(
        val kind: AssessmentKind,
        val rubric: Rubric,
        val packId: String,
        val packVersion: String,
        val allowedExerciseIds: List<String>,
        val promptVersion: String,
        val sampling: Sampling,
        val messages: List<ChatMessage>,
        val answer: String,
        val asrConfidenceLow: Boolean,
        val turnId: String?,
        val recordingId: String?,
        val sessionId: String?,
        /** Passed to skill intake only; never to the model. */
        val topic: String? = null,
        /** Names this evaluation in failure messages, for example "evaluation". */
        val label: String,
        /** Names the stored record in failure messages, for example "assessment". */
        val recordLabel: String
    )

    suspend fun FlowCollector<EvaluationProgress>.run(spec: Spec) {
        val allowedDimensionKeys = spec.rubric.dimensions.map { it.key }
        val jsonSchema = EvaluationSchemaGenerator.generateJsonSchema(
            allowedDimensionKeys = allowedDimensionKeys,
            allowedExerciseIds = spec.allowedExerciseIds
        )

        val model = modelRepository.activeChatModel()
        if (model == null) {
            emit(EvaluationProgress.Failed("No installed chat model available for ${spec.label}"))
            return
        }
        emit(EvaluationProgress.LoadingModel(model.id))
        if (residencyManager == null) {
            llmEngine.loadIfNotReady(model)?.let { reason ->
                emit(EvaluationProgress.Failed("Failed to load model ${model.id}: $reason"))
                return
            }
        }

        suspend fun generate(messages: List<ChatMessage>): String {
            val request = GenerationRequest(messages, spec.sampling, MAX_TOKENS, jsonSchema = jsonSchema)
            val output = StringBuilder()
            var tokenCount = 0
            residencyManager.runWith(model) {
                llmEngine.generate(request).collect { token ->
                    output.append(token.text)
                    tokenCount++
                    emit(EvaluationProgress.Evaluating(tokenCount))
                }
            }
            return output.toString()
        }

        fun validate(output: String) = EvaluationValidator.parseAndValidate(
            jsonString = output,
            userAnswer = spec.answer,
            allowedDimensionKeys = allowedDimensionKeys.toSet(),
            allowedExerciseIds = spec.allowedExerciseIds.toSet()
        )

        emit(EvaluationProgress.Evaluating(0))
        val firstOutput = try {
            generate(spec.messages)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(EvaluationProgress.Failed("Inference error: ${e.message}"))
            return
        }

        emit(EvaluationProgress.Validating)
        val report = when (val first = validate(firstOutput)) {
            is EvaluationValidationResult.Valid -> first.report
            is EvaluationValidationResult.Invalid -> {
                // One retry, told what was wrong (Task 3); a second failure is reported, not hidden.
                val errors = first.errors.describe()
                emit(EvaluationProgress.Retrying(errors))
                val retryMessages = EvaluationPromptBuilder.buildRetryPrompt(
                    originalMessages = spec.messages,
                    previousOutput = firstOutput,
                    validationErrors = errors
                )
                val retryOutput = try {
                    generate(retryMessages)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emit(EvaluationProgress.Failed("Retry inference error: ${e.message}"))
                    return
                }
                emit(EvaluationProgress.Validating)
                when (val retry = validate(retryOutput)) {
                    is EvaluationValidationResult.Valid -> retry.report
                    is EvaluationValidationResult.Invalid -> {
                        val label = spec.label.replaceFirstChar { it.uppercase() }
                        emit(
                            EvaluationProgress.Failed(
                                "$label failed validation after retry: ${retry.errors.describe()}",
                                invalidOutput = true
                            )
                        )
                        return
                    }
                }
            }
        }

        val record = AssessmentRecord(
            id = UUID.randomUUID().toString(),
            turnId = spec.turnId ?: "",
            kind = spec.kind,
            rubricId = spec.rubric.id,
            rubricVersion = spec.rubric.version,
            packId = spec.packId,
            packVersion = spec.packVersion,
            promptVersion = spec.promptVersion,
            modelId = model.id,
            samplingParameters = spec.sampling.toProvenanceJson(),
            evidence = EvaluationValidator.extractAllEvidence(report),
            confidence = computeAssessmentConfidence(
                answerWordCount = countWords(spec.answer),
                asrConfidenceLow = spec.asrConfidenceLow,
                notAssessableCount = report.notAssessable.size,
                totalDimensionsCount = allowedDimensionKeys.size
            ),
            report = report,
            createdAtMs = System.currentTimeMillis()
        )

        val saved = evaluationRepository.saveAssessment(record, spec.recordingId, spec.sessionId)
        if (saved is DomainResult.Failure) {
            emit(EvaluationProgress.Failed("Failed to store ${spec.recordLabel}: ${saved.message}"))
            return
        }

        // Feed skills, review cards and recurring patterns (M10 Task 3a). A failure here never
        // loses the assessment, which is already stored.
        val sessionId = spec.sessionId
        if (skillIntake != null && !sessionId.isNullOrBlank()) {
            try {
                skillIntake.onAssessmentStored(record, sessionId, spec.rubric.dimensions.associate { it.key to it.name }, spec.topic)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Skills catch up from later assessments; the user still gets this feedback.
            }
        }

        emit(EvaluationProgress.Completed(record))
    }

    private fun List<EvaluationValidationError>.describe(): String = joinToString("; ") { "${it.field}: ${it.message}" }

    private fun countWords(text: String): Int = text.split(WORD_SEPARATORS).count { it.isNotBlank() }

    companion object {
        /** Room for a full rubric report with evidence quotes. */
        const val MAX_TOKENS = 1536
        private val WORD_SEPARATORS = Regex("[\\s\\p{Punct}]+")
    }
}
