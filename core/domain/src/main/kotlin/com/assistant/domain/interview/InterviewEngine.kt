package com.assistant.domain.interview

import kotlinx.coroutines.CancellationException
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.knowledge.RetrieveEvidenceUseCase
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.prompt.InterviewPromptBuilder
import com.assistant.domain.prompt.InterviewStylePrompts
import com.assistant.domain.prompt.QuestionKind
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import com.assistant.domain.session.Turn
import com.assistant.domain.session.TurnRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * A session paired with its decoded interview state, returned after every transition.
 *
 * @property justClosedQuestion Set only by [InterviewEngine.submitAnswer] when this transition
 *   moved past a question (action NEXT, or completion) - the full record for that question,
 *   including every follow-up/challenge answer given to it. Callers use this to run content and
 *   communication evaluation on a question once it is fully answered, then feed the content band
 *   back through [InterviewEngine.applyContentBand] (ARCHITECTURE.md section 7, F7.7, decision 12).
 */
data class InterviewSnapshot(
    val session: Session,
    val state: InterviewState,
    val justClosedQuestion: InterviewQuestionRecord? = null,
    /** Set when this transition finished a loop stage (P2.5, decision 68): its answers can be evaluated now. */
    val endedStageIndex: Int? = null
)

@Serializable
private data class DecideResponse(val action: String, val reason: String)

/**
 * Drives the interview state machine from ARCHITECTURE.md section 9:
 * Configure -> Ask -> AwaitAnswer -> Decide -> {FollowUp, Challenge, NextQuestion} -> ... -> Report.
 *
 * Covers F7.1-F7.7, PLAN.md M6 Task 1. State is persisted via [SessionRepository] after every
 * transition (N3), so [resume] can continue a killed interview at the same question. Follow-up
 * and challenge limits are enforced here in code regardless of what the model's `Decide` call
 * returns, never left to the model alone (ARCHITECTURE.md section 9, Hard Rule 4).
 */
class InterviewEngine(
    private val sessionRepository: SessionRepository,
    private val llmEngine: LlmEngine,
    private val modelRepository: ModelRepository,
    private val residencyManager: ModelResidencyManager? = null,
    private val retrieveEvidenceUseCase: RetrieveEvidenceUseCase? = null,
    private val learningRepository: LearningRepository? = null,
    /** Loads each loop stage's pack (P2.5); without it every stage uses the pack passed in. */
    private val coachingPackRepository: CoachingPackRepository? = null,
    /** Reads earlier stages' content assessments for carry-over notes (P2.5 Task 5). */
    private val evaluationRepository: EvaluationRepository? = null
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        /** One try plus one retry for model output that fails validation. */
        private const val GENERATION_ATTEMPTS = 2

        private val strictJson = Json { ignoreUnknownKeys = false; isLenient = false }

        /** Strictly parses a Decide reply; null when it is not valid JSON with a known action (F14). */
        internal fun parseDecide(raw: String): DecideAction? {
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

    /** Configure + first Ask. */
    suspend fun start(
        mode: InterviewMode,
        topic: String,
        pack: CoachingPack,
        difficulty: InterviewDifficulty = InterviewDifficulty.MEDIUM,
        challengeModeEnabled: Boolean = false,
        useLibrary: Boolean = false,
        framework: BehaviouralFramework? = null,
        targetQuestionCount: Int = 5,
        style: InterviewerStyle? = null
    ): DomainResult<InterviewSnapshot> {
        val state = InterviewState(
            mode = mode,
            topic = topic,
            packId = pack.id,
            packVersion = pack.version,
            challengeModeEnabled = challengeModeEnabled,
            useLibrary = useLibrary,
            framework = framework,
            targetQuestionCount = targetQuestionCount,
            difficulty = difficulty,
            style = style
        )
        return begin(state, pack, sessionMode = mode.name.lowercase())
    }

    /**
     * Starts a loop (P2.5 Task 3, decision 64): all of [loop]'s stages in one session, in order.
     * Each stage's pack must be installed. [focus] fills the stages' topics.
     */
    suspend fun startLoop(
        loop: LoopTemplate,
        focus: String,
        difficulty: InterviewDifficulty = InterviewDifficulty.MEDIUM,
        challengeModeEnabled: Boolean = false,
        useLibrary: Boolean = false,
        style: InterviewerStyle? = null
    ): DomainResult<InterviewSnapshot> {
        if (focus.isBlank()) return DomainResult.Failure("Enter a focus for the loop")
        val repository = coachingPackRepository ?: return DomainResult.Failure("Packs are not available")
        val packs = loop.stages.map { it.packId }.distinct().associateWith { repository.getPack(it) }
        val missing = packs.filterValues { it == null }.keys
        if (missing.isNotEmpty()) return DomainResult.Failure("Missing packs for this loop: ${missing.joinToString()}")
        val stages = loop.stages.map { it.toStage(focus, packs.getValue(it.packId)!!.version) }
        val first = stages.first()
        val state = InterviewState(
            mode = first.mode,
            topic = first.topic,
            packId = first.packId,
            packVersion = first.packVersion,
            challengeModeEnabled = challengeModeEnabled,
            useLibrary = useLibrary,
            framework = first.framework,
            targetQuestionCount = loop.questionCount,
            difficulty = difficulty,
            style = style,
            stages = stages,
            loopId = loop.id
        )
        return begin(state, packs.getValue(first.packId)!!, sessionMode = loop.id)
    }

    /** Creates the session, asks the first question and saves (shared by single interviews and loops). */
    private suspend fun begin(state: InterviewState, pack: CoachingPack, sessionMode: String): DomainResult<InterviewSnapshot> {
        val model = resolveChatModel()
            ?: return DomainResult.Failure("No installed chat model available for the interview")

        val session = Session(
            id = UUID.randomUUID().toString(),
            type = SessionType.INTERVIEW,
            mode = sessionMode,
            packId = pack.id,
            packVersion = pack.version
        )
        // Generate before saving anything, so a failed first question leaves no empty session (F11).
        val openingProbe = openingProbe(state)
        val questionText = try {
            generateQuestion(model, state, pack, QuestionKind.NEW, null, null, openingProbe)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return DomainResult.Failure("Failed to generate the first question: ${e.message}")
        }

        // Persist the session row first: Turn has a foreign key on session_id, so the session
        // must exist before the first question's Turn can be inserted (found via device testing -
        // the in-memory fakes used in unit tests don't enforce foreign keys, so this was missed).
        sessionRepository.saveSession(session)

        val questionTurn = Turn(
            id = UUID.randomUUID().toString(),
            sessionId = session.id,
            turnIndex = 0,
            role = TurnRole.ASSISTANT,
            text = questionText,
            sourceLabel = "Interview question"
        )
        sessionRepository.saveTurn(questionTurn)

        val record = InterviewQuestionRecord(
            index = 0,
            questionText = questionText,
            questionTurnId = questionTurn.id,
            difficulty = state.difficulty,
            probesCovered = listOfNotNull(openingProbe)
        )
        val newState = state.copy(questions = listOf(record))
        val persistedSession = session.copy(stateJson = json.encodeToString(InterviewState.serializer(), newState))
        sessionRepository.saveSession(persistedSession)

        return DomainResult.Success(InterviewSnapshot(persistedSession, newState))
    }

    /** AwaitAnswer -> Decide -> {FollowUp, Challenge, NextQuestion}, persisting after each step. */
    suspend fun submitAnswer(
        sessionId: String,
        pack: CoachingPack,
        answerText: String,
        /** The saved recording when the answer was spoken (P2.5, IS7). */
        recordingId: String? = null
    ): DomainResult<InterviewSnapshot> {
        if (answerText.isBlank()) {
            return DomainResult.Failure("Answer is empty")
        }

        val session = sessionRepository.getSession(sessionId)
            ?: return DomainResult.Failure("Interview session not found")
        val state = decodeState(session.stateJson)
            ?: return DomainResult.Failure("Interview state is missing or corrupt")
        if (state.phase == InterviewPhase.COMPLETED) {
            return DomainResult.Failure("This interview has already completed")
        }
        val currentRecord = state.currentQuestion
            ?: return DomainResult.Failure("No active question to answer")

        val model = resolveChatModel()
            ?: return DomainResult.Failure("No installed chat model available for the interview")

        // 1. The answer turn is saved only once the next step has its text, so a failed step
        //    leaves the session exactly as it was and the answer can be sent again (F11).
        val existingTurns = sessionRepository.getTurnsForSession(sessionId).first()
        val answerTurn = Turn(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            turnIndex = existingTurns.size,
            role = TurnRole.USER,
            text = answerText.trim()
        )

        val updatedRecord = currentRecord.copy(
            answerTurnIds = currentRecord.answerTurnIds + answerTurn.id,
            answerTexts = currentRecord.answerTexts + answerTurn.text,
            answerRecordingIds = currentRecord.answerRecordingIds + listOfNotNull(recordingId)
        )
        val workingState = state.copy(questions = state.questions.dropLast(1) + updatedRecord)

        return try {
            advanceAfterAnswer(session, workingState, pack, updatedRecord, answerText, answerTurn, model)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure("Could not prepare the next question: ${e.message}")
        }
    }

    private suspend fun advanceAfterAnswer(
        session: Session,
        workingState: InterviewState,
        pack: CoachingPack,
        answeredRecord: InterviewQuestionRecord,
        answerText: String,
        answerTurn: Turn,
        model: com.assistant.domain.model.InstalledModel
    ): DomainResult<InterviewSnapshot> {
        var updatedRecord = answeredRecord

        // 2a. A deep-dive asks its probes in a fixed order, chosen by code (decision 65, IS5).
        if (workingState.currentStage.kind == StageKind.DEEP_DIVE) {
            val probe = DeepDiveProbe.next(updatedRecord.probesCovered)
                ?: return advanceToNextOrComplete(session, workingState, pack, model, answerTurn)
            val probeText = generateQuestion(model, workingState, pack, QuestionKind.FOLLOW_UP, updatedRecord.questionText, answerText, probe)
            val probeTurn = appendQuestionTurn(session.id, probeText, pendingAnswer = answerTurn)
            val probed = updatedRecord.copy(
                questionTurnId = probeTurn.id,
                questionText = probeText,
                probesCovered = updatedRecord.probesCovered + probe
            )
            return persistAndReturn(session, workingState.copy(questions = workingState.questions.dropLast(1) + probed))
        }

        // 2. Decide, with code-enforced limits (ARCHITECTURE.md section 9).
        val followUpBudgetRemaining = followUpBudgetRemaining(workingState.style, updatedRecord)
        val challengeAllowed = challengeAllowed(workingState.style, workingState.challengeModeEnabled, updatedRecord)

        val decision = try {
            decide(model, updatedRecord.questionText, answerText, challengeAllowed, followUpBudgetRemaining)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Decision(DecideAction.NEXT, usedFallback = true) // never stall the interview on a Decide failure
        }
        val requestedAction = decision.action
        if (decision.usedFallback) {
            // Recorded so a model that keeps failing Decide is visible, not silent (F14).
            updatedRecord = updatedRecord.copy(decideFallbacks = updatedRecord.decideFallbacks + 1)
        }
        val decidedState = workingState.copy(questions = workingState.questions.dropLast(1) + updatedRecord)

        val effectiveAction = when {
            requestedAction == DecideAction.FOLLOW_UP && followUpBudgetRemaining <= 0 -> DecideAction.NEXT
            requestedAction == DecideAction.CHALLENGE && !challengeAllowed ->
                if (followUpBudgetRemaining > 0) DecideAction.FOLLOW_UP else DecideAction.NEXT
            else -> requestedAction
        }

        return when (effectiveAction) {
            DecideAction.FOLLOW_UP -> advanceWithFollowUp(session, decidedState, pack, updatedRecord, answerText, model, answerTurn)
            DecideAction.CHALLENGE -> advanceWithChallenge(session, decidedState, pack, updatedRecord, answerText, model, answerTurn)
            DecideAction.NEXT -> advanceToNextOrComplete(session, decidedState, pack, model, answerTurn)
        }
    }

    /**
     * Gives one hint for the current question when the interviewer style allows it (P2.5, IS2).
     * The hint is stored on the question record and as an assistant turn labelled "Hint".
     */
    suspend fun requestHint(sessionId: String, partialAnswer: String? = null): DomainResult<InterviewSnapshot> {
        val session = sessionRepository.getSession(sessionId)
            ?: return DomainResult.Failure("Interview session not found")
        val state = decodeState(session.stateJson)
            ?: return DomainResult.Failure("Interview state is missing or corrupt")
        val record = state.currentQuestion
            ?: return DomainResult.Failure("No active question")
        if (state.phase == InterviewPhase.COMPLETED || !hintAllowed(state.style, record)) {
            return DomainResult.Failure("A hint is not available for this question")
        }
        val model = resolveChatModel()
            ?: return DomainResult.Failure("No installed chat model available for the interview")
        val messages = InterviewPromptBuilder.buildHintPrompt(
            record.questionText, partialAnswer, state.style?.let(InterviewStylePrompts::policyFor)
        )
        val hint = try {
            generateValidated(model, GenerationRequest(messages = messages, sampling = questionSampling, maxTokens = 128))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return DomainResult.Failure("Could not produce a hint: ${e.message}")
        }
        appendQuestionTurn(sessionId, hint, sourceLabel = "Hint")
        val newState = state.copy(questions = state.questions.dropLast(1) + record.copy(hintText = hint))
        return persistAndReturn(session, newState)
    }

    /** Ends the interview early (Task 6 "end early"), without generating another question. */
    suspend fun endEarly(sessionId: String): DomainResult<InterviewSnapshot> {
        val session = sessionRepository.getSession(sessionId)
            ?: return DomainResult.Failure("Interview session not found")
        val state = decodeState(session.stateJson)
            ?: return DomainResult.Failure("Interview state is missing or corrupt")
        if (state.phase == InterviewPhase.COMPLETED) {
            return DomainResult.Success(InterviewSnapshot(session, state))
        }
        val completedState = state.copy(phase = InterviewPhase.COMPLETED)
        val completedSession = session.copy(endedAt = System.currentTimeMillis())
        return persistAndReturn(completedSession, completedState, state.currentQuestion, state.stageIndex.takeIf { state.isLoop })
    }

    /**
     * True when [session] is an interview whose saved state is waiting for an answer to a question,
     * so it can be resumed (SPEC.md H7). Interview sessions are not marked completed in their status;
     * the saved phase is what says whether they finished.
     */
    fun isAwaitingAnswer(session: Session): Boolean {
        if (session.type != SessionType.INTERVIEW || session.status == SessionStatus.CANCELLED) return false
        val state = decodeState(session.stateJson) ?: return false
        return state.phase == InterviewPhase.AWAITING_ANSWER && state.currentQuestion != null
    }

    /** Loads the persisted session and state so a killed interview can continue (N3). */
    suspend fun resume(sessionId: String): DomainResult<InterviewSnapshot> {
        val session = sessionRepository.getSession(sessionId)
            ?: return DomainResult.Failure("Interview session not found")
        val state = decodeState(session.stateJson)
            ?: return DomainResult.Failure("Interview state is missing or corrupt")
        return DomainResult.Success(InterviewSnapshot(session, state))
    }

    /**
     * Pure difficulty-adaptation rule (F7.7): one step up after two consecutive content bands
     * of 4+, one step down after two consecutive bands of 2 or less. Called by the content
     * evaluation wiring (M6 Task 4) once a band is known; has no LLM or I/O dependency itself.
     */
    fun recordContentBand(state: InterviewState, band: Int): InterviewState {
        val isHigh = band >= 4
        val isLow = band <= 2

        var consecutiveHigh = if (isHigh) state.consecutiveHighBands + 1 else 0
        var consecutiveLow = if (isLow) state.consecutiveLowBands + 1 else 0
        var difficulty = state.difficulty

        if (consecutiveHigh >= 2) {
            difficulty = stepUp(difficulty)
            consecutiveHigh = 0
        } else if (consecutiveLow >= 2) {
            difficulty = stepDown(difficulty)
            consecutiveLow = 0
        }

        return state.copy(
            difficulty = difficulty,
            consecutiveHighBands = consecutiveHigh,
            consecutiveLowBands = consecutiveLow
        )
    }

    private fun stepUp(difficulty: InterviewDifficulty): InterviewDifficulty = when (difficulty) {
        InterviewDifficulty.EASY -> InterviewDifficulty.MEDIUM
        InterviewDifficulty.MEDIUM -> InterviewDifficulty.HARD
        InterviewDifficulty.HARD -> InterviewDifficulty.HARD
    }

    private fun stepDown(difficulty: InterviewDifficulty): InterviewDifficulty = when (difficulty) {
        InterviewDifficulty.HARD -> InterviewDifficulty.MEDIUM
        InterviewDifficulty.MEDIUM -> InterviewDifficulty.EASY
        InterviewDifficulty.EASY -> InterviewDifficulty.EASY
    }

    private suspend fun advanceWithFollowUp(
        session: Session,
        state: InterviewState,
        pack: CoachingPack,
        currentRecord: InterviewQuestionRecord,
        previousAnswer: String,
        model: com.assistant.domain.model.InstalledModel,
        pendingAnswer: Turn
    ): DomainResult<InterviewSnapshot> {
        val followUpText = generateQuestion(model, state, pack, QuestionKind.FOLLOW_UP, currentRecord.questionText, previousAnswer)
        val followUpTurn = appendQuestionTurn(session.id, followUpText, pendingAnswer = pendingAnswer)

        val updatedRecord = currentRecord.copy(
            followUpCount = currentRecord.followUpCount + 1,
            questionTurnId = followUpTurn.id,
            questionText = followUpText
        )
        val newState = state.copy(questions = state.questions.dropLast(1) + updatedRecord)
        return persistAndReturn(session, newState)
    }

    private suspend fun advanceWithChallenge(
        session: Session,
        state: InterviewState,
        pack: CoachingPack,
        currentRecord: InterviewQuestionRecord,
        previousAnswer: String,
        model: com.assistant.domain.model.InstalledModel,
        pendingAnswer: Turn
    ): DomainResult<InterviewSnapshot> {
        val challengeText = generateQuestion(model, state, pack, QuestionKind.CHALLENGE, currentRecord.questionText, previousAnswer)
        val challengeTurn = appendQuestionTurn(session.id, challengeText, pendingAnswer = pendingAnswer)

        val updatedRecord = currentRecord.copy(
            challengeUsed = true,
            questionTurnId = challengeTurn.id,
            questionText = challengeText
        )
        val newState = state.copy(questions = state.questions.dropLast(1) + updatedRecord)
        return persistAndReturn(session, newState)
    }

    private suspend fun advanceToNextOrComplete(
        session: Session,
        state: InterviewState,
        pack: CoachingPack,
        model: com.assistant.domain.model.InstalledModel,
        pendingAnswer: Turn
    ): DomainResult<InterviewSnapshot> {
        val closingRecord = state.questions.last()
        val askedSummaries = state.askedQuestionSummaries + summarize(closingRecord.originalQuestionText)

        val stageDone = state.questionsInCurrentStage >= state.currentStage.questionCount
        val lastStage = state.stageIndex >= state.effectiveStages.lastIndex
        val endedStage = if (state.isLoop && stageDone) state.stageIndex else null
        if (stageDone && lastStage) {
            val completedState = state.copy(phase = InterviewPhase.COMPLETED, askedQuestionSummaries = askedSummaries)
            val completedSession = session.copy(endedAt = System.currentTimeMillis())
            sessionRepository.saveTurn(pendingAnswer)
            return persistAndReturn(completedSession, completedState, closingRecord, endedStage)
        }

        var stateForNextQuestion = state.copy(askedQuestionSummaries = askedSummaries)
        var nextPack = pack
        if (stageDone) {
            stateForNextQuestion = stateForNextQuestion.atStage(state.stageIndex + 1)
            nextPack = coachingPackRepository?.getPack(stateForNextQuestion.packId) ?: pack
        }
        val nextProbe = openingProbe(stateForNextQuestion)
        val nextQuestionText = generateQuestion(model, stateForNextQuestion, nextPack, QuestionKind.NEW, null, null, nextProbe)
        val nextQuestionTurn = appendQuestionTurn(session.id, nextQuestionText, pendingAnswer = pendingAnswer)

        val nextRecord = InterviewQuestionRecord(
            index = state.questions.size,
            questionText = nextQuestionText,
            originalQuestionText = nextQuestionText,
            questionTurnId = nextQuestionTurn.id,
            difficulty = stateForNextQuestion.difficulty,
            stageIndex = stateForNextQuestion.stageIndex,
            probesCovered = listOfNotNull(nextProbe)
        )
        val newState = stateForNextQuestion.copy(questions = state.questions + nextRecord)
        return persistAndReturn(session, newState, closingRecord, endedStage)
    }

    /**
     * Applies the F7.7 difficulty-adaptation rule and persists the result. Called by the UI/
     * orchestration layer once content evaluation of [InterviewSnapshot.justClosedQuestion]
     * produces a band (decision 12) - [InterviewEngine] itself has no evaluation dependency.
     */
    suspend fun applyContentBand(sessionId: String, band: Int): DomainResult<InterviewSnapshot> {
        val session = sessionRepository.getSession(sessionId)
            ?: return DomainResult.Failure("Interview session not found")
        val state = decodeState(session.stateJson)
            ?: return DomainResult.Failure("Interview state is missing or corrupt")
        val newState = recordContentBand(state, band)
        return persistAndReturn(session, newState)
    }

    /** Saves [pendingAnswer] (when given) and then the question turn after it. */
    private suspend fun appendQuestionTurn(
        sessionId: String,
        text: String,
        sourceLabel: String = "Interview question",
        pendingAnswer: Turn? = null
    ): Turn {
        pendingAnswer?.let { sessionRepository.saveTurn(it) }
        val existingTurns = sessionRepository.getTurnsForSession(sessionId).first()
        val turn = Turn(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            turnIndex = existingTurns.size,
            role = TurnRole.ASSISTANT,
            text = text,
            sourceLabel = sourceLabel
        )
        sessionRepository.saveTurn(turn)
        return turn
    }

    private suspend fun persistAndReturn(
        session: Session,
        state: InterviewState,
        justClosedQuestion: InterviewQuestionRecord? = null,
        endedStageIndex: Int? = null
    ): DomainResult<InterviewSnapshot> {
        val persistedSession = session.copy(stateJson = encodeState(state))
        sessionRepository.saveSession(persistedSession)
        return DomainResult.Success(InterviewSnapshot(persistedSession, state, justClosedQuestion, endedStageIndex))
    }

    private fun summarize(questionText: String): String =
        questionText.lineSequence().firstOrNull()?.take(140) ?: questionText.take(140)

    /**
     * Recommends interview topics weighted toward due review cards and weakest skills (F7.7).
     */
    suspend fun suggestAdaptiveTopics(): List<String> {
        if (learningRepository == null) return emptyList()
        val now = System.currentTimeMillis()
        val dueCards = learningRepository.getDueReviewCards(now)
        val skills = learningRepository.getSkillsFlow().firstOrNull() ?: emptyList()
        val weakSkills = skills.filter { !it.isProvisional && it.level != null }.sortedBy { it.level }

        val topics = mutableListOf<String>()
        dueCards.forEach { card ->
            card.topic?.let { if (it.isNotBlank() && it !in topics) topics.add(it) }
            val skillName = card.skillId.replace('_', ' ')
            if (skillName !in topics) topics.add(skillName)
        }
        weakSkills.forEach { skill ->
            val name = skill.name.ifBlank { skill.id.replace('_', ' ') }
            if (name !in topics) topics.add(name)
        }
        return topics
    }

    private suspend fun generateQuestion(
        model: com.assistant.domain.model.InstalledModel,
        state: InterviewState,
        pack: CoachingPack,
        kind: QuestionKind,
        previousQuestion: String?,
        previousAnswer: String?,
        probe: DeepDiveProbe? = null
    ): String {
        val evidenceChunks = if (state.useLibrary && retrieveEvidenceUseCase != null) {
            retrieveEvidenceUseCase.execute(query = previousAnswer ?: state.topic).evidenceChunks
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

    /**
     * Generates interview text and validates it (Hard Rule 4, F12): one retry, then
     * [InvalidGeneratedTextException], which callers turn into a typed failure.
     */
    private suspend fun generateValidated(
        model: com.assistant.domain.model.InstalledModel,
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

    /** The probe a new question opens with: [DeepDiveProbe.CONTEXT] for a deep-dive stage. */
    private fun openingProbe(state: InterviewState): DeepDiveProbe? =
        if (state.currentStage.kind == StageKind.DEEP_DIVE) DeepDiveProbe.CONTEXT else null

    /** Weakest dimensions so far from earlier stages' stored content assessments (IS4); null for stage 1. */
    private suspend fun carryOverNote(state: InterviewState): String? {
        if (!state.isLoop || state.stageIndex == 0 || evaluationRepository == null) return null
        val earlier = state.questions.filter { it.stageIndex < state.stageIndex }
            .mapNotNull { evaluationRepository.contentAssessmentFor(it) }
        return CarryOver.note(earlier)
    }

    private suspend fun decide(
        model: com.assistant.domain.model.InstalledModel,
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

    private data class Decision(val action: DecideAction, val usedFallback: Boolean)

    private suspend fun runGeneration(model: com.assistant.domain.model.InstalledModel, request: GenerationRequest): String {
        ensureModelLoaded(model)
        val accumulator = StringBuilder()
        val block: suspend () -> Unit = {
            llmEngine.generate(request).collect { token -> accumulator.append(token.text) }
        }
        if (residencyManager != null) {
            residencyManager.withModel(model) { block() }
        } else {
            block()
        }
        return accumulator.toString()
    }

    private suspend fun ensureModelLoaded(model: com.assistant.domain.model.InstalledModel) {
        if (residencyManager != null) return // residency manager owns load/unload (ARCHITECTURE.md section 4)
        val currentState = llmEngine.state.value
        val alreadyReady = (currentState is EngineState.Ready && currentState.modelId == model.id) ||
            (currentState is EngineState.Generating && currentState.modelId == model.id)
        if (!alreadyReady) {
            val result = llmEngine.load(model)
            if (result !is LoadResult.Success) {
                val reason = (result as? LoadResult.Failed)?.reason ?: "Unknown load error"
                throw IllegalStateException("Failed to load model ${model.id}: $reason")
            }
        }
    }

    private suspend fun resolveChatModel(): com.assistant.domain.model.InstalledModel? {
        val installed = modelRepository.getInstalledModelsByRole(ModelRole.CHAT)
        return installed.firstOrNull { it.status == ModelStatus.INSTALLED } ?: installed.firstOrNull()
    }

    private fun encodeState(state: InterviewState): String = json.encodeToString(InterviewState.serializer(), state)

    private fun decodeState(stateJson: String?): InterviewState? {
        if (stateJson.isNullOrBlank()) return null
        return try {
            json.decodeFromString(InterviewState.serializer(), stateJson)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
