package com.assistant.domain.evaluation

import com.assistant.domain.common.BehaviouralFramework
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.prompt.EvaluationPromptBuilder
import com.assistant.domain.prompt.PromptConstants
import com.assistant.domain.prompt.SpeechFactsContext
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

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
    llmEngine: LlmEngine,
    private val coachingPackRepository: CoachingPackRepository,
    evaluationRepository: EvaluationRepository,
    modelRepository: ModelRepository,
    residencyManager: ModelResidencyManager? = null,
    skillIntake: AssessmentListener? = null
) {

    private val runner = StructuredEvaluationRunner(llmEngine, evaluationRepository, modelRepository, residencyManager, skillIntake)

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

        val builtIn = BuiltInPacks.COMMUNICATION_MASTERY_PACK
        val activePack = coachingPackRepository.getActivePack().first() ?: builtIn
        val baseRubric = activePack.rubrics.firstOrNull() ?: builtIn.rubrics.first()
        val rubric = BehaviouralFrameworkRubric.extend(baseRubric, request.behaviouralFramework)
        // A pack without exercises still gets recommendations: the built-in pack's (S8).
        val exercises = activePack.exercises.ifEmpty { builtIn.exercises }

        val messages = EvaluationPromptBuilder.buildCommunicationEvaluationPrompt(
            userAnswer = request.userAnswer,
            questionOrPrompt = request.questionOrPrompt,
            rubric = rubric,
            exercises = activePack.exercises,
            speechFacts = request.speechFacts
        )

        with(runner) {
            run(
                StructuredEvaluationRunner.Spec(
                    kind = AssessmentKind.COMMUNICATION,
                    rubric = rubric,
                    packId = activePack.id,
                    packVersion = activePack.version,
                    allowedExerciseIds = exercises.map { it.id },
                    promptVersion = PromptConstants.PROMPT_VERSION_COMMUNICATION_EVAL,
                    sampling = samplingParams,
                    messages = messages,
                    answer = request.userAnswer,
                    asrConfidenceLow = request.asrConfidenceLow,
                    turnId = request.turnId,
                    recordingId = request.recordingId,
                    sessionId = request.sessionId,
                    label = "evaluation",
                    recordLabel = "assessment"
                )
            )
        }
    }
}
