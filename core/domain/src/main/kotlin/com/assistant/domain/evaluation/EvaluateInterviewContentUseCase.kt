package com.assistant.domain.evaluation

import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.prompt.EvaluationPromptBuilder
import com.assistant.domain.prompt.PromptConstants
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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
    llmEngine: LlmEngine,
    evaluationRepository: EvaluationRepository,
    modelRepository: ModelRepository,
    residencyManager: ModelResidencyManager? = null,
    skillIntake: AssessmentListener? = null
) {

    private val runner = StructuredEvaluationRunner(llmEngine, evaluationRepository, modelRepository, residencyManager, skillIntake)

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

        val allowedExerciseIds = request.pack.exercises.map { it.id }
        if (allowedExerciseIds.isEmpty()) {
            emit(EvaluationProgress.Failed("Pack '${request.pack.id}' has no exercises to recommend"))
            return@flow
        }

        val messages = EvaluationPromptBuilder.buildContentEvaluationPrompt(
            question = request.question,
            answer = request.answer,
            rubric = rubric,
            exercises = request.pack.exercises
        )

        with(runner) {
            run(
                StructuredEvaluationRunner.Spec(
                    kind = AssessmentKind.CONTENT,
                    rubric = rubric,
                    packId = request.pack.id,
                    packVersion = request.pack.version,
                    allowedExerciseIds = allowedExerciseIds,
                    promptVersion = PromptConstants.PROMPT_VERSION_INTERVIEW_CONTENT_EVAL,
                    sampling = samplingParams,
                    messages = messages,
                    answer = request.answer,
                    asrConfidenceLow = request.asrConfidenceLow,
                    turnId = request.turnId,
                    recordingId = request.recordingId,
                    sessionId = request.sessionId,
                    topic = request.topic,
                    label = "content evaluation",
                    recordLabel = "content assessment"
                )
            )
        }
    }
}
