package com.assistant.domain.interview

import com.assistant.domain.prompt.EvidenceSource
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.prompt.InterviewPromptBuilder
import com.assistant.domain.prompt.InterviewStylePrompts
import com.assistant.domain.prompt.QuestionKind
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.loadIfNotReady
import com.assistant.domain.residency.runWith
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class DecideResponse(val action: String, val reason: String)

/** The Decide call's answer; [usedFallback] when the model's reply was invalid twice (F14). */
internal data class Decision(val action: DecideAction, val usedFallback: Boolean)

/**
 * Every model call an interview makes (PRAGMA_FINDINGS S2): questions, follow-ups and challenges
 * with their prompt context (retrieval, profile, carry-over), the Decide call, and hints. Output
 * is validated before it is returned (Hard Rule 4); [InterviewEngine] owns the state transitions.
 */
internal class InterviewQuestionGenerator(
    private val llmEngine: LlmEngine,
    private val residencyManager: ModelResidencyManager?,
    private val retrieveEvidenceUseCase: EvidenceSource?,
    private val learningRepository: LearningRepository?,
    private val evaluationRepository: EvaluationRepository?
) {

    companion object {
        /** One try plus one retry for model output that fails validation. */
        private const val GENERATION_ATTEMPTS = 2

        private val strictJson = Json { ignoreUnknownKeys = false; isLenient = false }

        /** Strictly parses a Decide reply; null when it is not valid JSON with a known action (F14). */
        fun parseDecide(raw: String): DecideAction? {
            val parsed = try {
                strictJson.decodeFromString(DecideResponse.serializer(), raw.trim())
            } catch (e: IllegalArgumentException) {
                return null // SerializationException is an IllegalArgumentException
            }
            return when (parsed.action) {
                "follow_up" -> DecideAction.FOLLOW_UP
                "challenge" -> DecideAction.CHALLENGE
                "next" -> DecideAction.NEXT
                else -> null
            }
        }
    }


    private val questionSampling = Sampling(temperature = 0.8f, topP = 0.9f, topK = 40, repeatPenalty = 1.1f)
    private val decideSampling = Sampling(temperature = 0.1f, topP = 0.9f, topK = 40, repeatPenalty = 1.1f)

    suspend fun generateQuestion(
        model: InstalledModel,
        state: InterviewState,
        pack: CoachingPack,
        kind: QuestionKind,
        previousQuestion: String?,
        previousAnswer: String?,
        probe: DeepDiveProbe? = null
    ): String {
        val evidenceChunks = if (state.useLibrary && retrieveEvidenceUseCase != null) {
            retrieveEvidenceUseCase.evidenceFor(previousAnswer ?: state.topic)
        } else {
            emptyList()
        }

        val profileSummary = if (learningRepository != null) {
            val confirmedItems = learningRepository.getConfirmedMemoryItems()
            val skills = learningRepository.getSkillsFlow().firstOrNull() ?: emptyList()
            LearningEngine.buildUserProfilePromptSection(confirmedItems, skills, maxTokens = 250).takeIf { it.isNotBlank() }
        } else null

        val messages = InterviewPromptBuilder.buildQuestionPrompt(
            mode = state.mode,
            topic = state.topic,
            difficulty = state.difficulty,
            pack = pack,
            framework = state.framework,
            askedQuestionSummaries = state.askedQuestionSummaries,
            kind = kind,
            previousQuestion = previousQuestion,
            previousAnswer = previousAnswer,
            evidenceChunks = evidenceChunks,
            profileSummary = profileSummary,
            stylePolicy = state.style?.let(InterviewStylePrompts::policyFor),
            stageKind = state.currentStage.kind,
            probe = probe,
            carryOverNote = if (kind == QuestionKind.NEW) carryOverNote(state) else null
        )
        val request = GenerationRequest(messages = messages, sampling = questionSampling, maxTokens = 256)
        return generateValidated(model, request)
    }

    /** One hint for [messages] (P2.5, IS2), validated like a question. */
    suspend fun hint(model: InstalledModel, messages: List<ChatMessage>): String =
        generateValidated(model, GenerationRequest(messages = messages, sampling = questionSampling, maxTokens = 128))

    /**
     * Generates interview text and validates it (Hard Rule 4, F12): one retry, then
     * [InvalidGeneratedTextException], which callers turn into a typed failure.
     */
    private suspend fun generateValidated(
        model: InstalledModel,
        request: GenerationRequest
    ): String {
        var lastReason = ""
        repeat(GENERATION_ATTEMPTS) {
            when (val result = GeneratedTextValidator.validate(runGeneration(model, request))) {
                is GeneratedTextValidator.Result.Valid -> return result.text
                is GeneratedTextValidator.Result.Invalid -> lastReason = result.reason
            }
        }
        throw InvalidGeneratedTextException(lastReason)
    }

    /** Weakest dimensions so far from earlier stages' stored content assessments (IS4); null for stage 1. */
    private suspend fun carryOverNote(state: InterviewState): String? {
        if (!state.isLoop || state.stageIndex == 0 || evaluationRepository == null) return null
        val earlier = state.questions.filter { it.stageIndex < state.stageIndex }
            .mapNotNull { evaluationRepository.contentAssessmentFor(it) }
        return CarryOver.note(earlier)
    }

    suspend fun decide(
        model: InstalledModel,
        question: String,
        answer: String,
        challengeAllowed: Boolean,
        followUpBudgetRemaining: Int
    ): Decision {
        val messages = InterviewPromptBuilder.buildDecidePrompt(question, answer, challengeAllowed, followUpBudgetRemaining)
        val request = GenerationRequest(
            messages = messages,
            sampling = decideSampling,
            maxTokens = 128,
            jsonSchema = InterviewPromptBuilder.DECIDE_JSON_SCHEMA
        )
        repeat(GENERATION_ATTEMPTS) {
            val parsed = parseDecide(runGeneration(model, request))
            if (parsed != null) return Decision(parsed, usedFallback = false)
        }
        // Still invalid after a retry: move on rather than stall, and say so (F14).
        return Decision(DecideAction.NEXT, usedFallback = true)
    }


    private suspend fun runGeneration(model: InstalledModel, request: GenerationRequest): String {
        ensureModelLoaded(model)
        val accumulator = StringBuilder()
        val block: suspend () -> Unit = {
            llmEngine.generate(request).collect { token -> accumulator.append(token.text) }
        }
        residencyManager.runWith(model) { block() }
        return accumulator.toString()
    }

    private suspend fun ensureModelLoaded(model: InstalledModel) {
        if (residencyManager != null) return // residency manager owns load/unload (ARCHITECTURE.md section 4)
        llmEngine.loadIfNotReady(model)?.let { reason ->
            throw IllegalStateException("Failed to load model ${model.id}: $reason")
        }
    }
}
