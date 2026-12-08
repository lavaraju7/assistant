package com.assistant.feature.interview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluateInterviewContentUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.InterviewContentEvaluationRequest
import com.assistant.domain.interview.BehaviouralFramework
import com.assistant.domain.interview.CodingAnswer
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.interview.InterviewEngine
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.interview.InterviewPhase
import com.assistant.domain.interview.InterviewPreferencesRepository
import com.assistant.domain.interview.InterviewQuestionRecord
import com.assistant.domain.interview.InterviewSnapshot
import com.assistant.domain.interview.InterviewState
import com.assistant.domain.interview.InterviewerStyle
import com.assistant.domain.interview.LoopCatalog
import com.assistant.domain.interview.LoopTemplate
import com.assistant.domain.interview.StageKind
import com.assistant.domain.interview.SystemDesignOutline
import com.assistant.domain.interview.contentAssessmentFor
import com.assistant.domain.interview.hintAllowed
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.speech.TtsEngine
import com.assistant.domain.speech.live.LiveNudge
import com.assistant.speech.SpokenAnswerInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/** Screen-level phase, distinct from [InterviewPhase] which is the persisted domain state. */
enum class InterviewScreenPhase {
    CONFIGURING,
    STARTING,
    ASKING,
    EVALUATING,
    COMPLETED,
    ERROR
}

/** One interview, or a loop of stages (P2.5, IS2). */
enum class InterviewSetupKind { SINGLE, LOOP }

/** Where a loop stands, for "Stage 2 of 4: System design" (P2.5 Task 10). */
data class StageProgress(
    val number: Int,
    val count: Int,
    val title: String,
    val kind: StageKind,
    val questionNumber: Int,
    val questionCount: Int
)

/** Answering aloud (P2.5 Task 8, IS7). */
enum class VoiceState { IDLE, RECORDING, TRANSCRIBING }

/** Which packs are offered for each mode (F7.1/F7.2); the three technical packs also cover scenario-based reasoning (F7.3). */
private val PACKS_BY_MODE: Map<InterviewMode, List<String>> = mapOf(
    InterviewMode.TECHNICAL to listOf("pack-technical-interview", "pack-system-design-interview", "pack-senior-engineer-interview"),
    InterviewMode.BEHAVIOURAL to listOf("pack-leadership-communication"),
    InterviewMode.SCENARIO to listOf("pack-technical-interview", "pack-system-design-interview", "pack-senior-engineer-interview")
)

data class InterviewUiState(
    val screenPhase: InterviewScreenPhase = InterviewScreenPhase.CONFIGURING,
    val hasChatModel: Boolean = true,
    val setupKind: InterviewSetupKind = InterviewSetupKind.SINGLE,
    val loops: List<LoopTemplate> = LoopCatalog.ALL,
    val selectedLoopId: String = LoopCatalog.ALL.first().id,
    /** Null is the standard interviewer (decision 62). */
    val style: InterviewerStyle? = null,
    val mode: InterviewMode = InterviewMode.TECHNICAL,
    val availablePacks: List<CoachingPack> = emptyList(),
    val selectedPackId: String = "",
    val topic: String = "",
    val difficulty: InterviewDifficulty = InterviewDifficulty.MEDIUM,
    val challengeModeEnabled: Boolean = false,
    val useLibrary: Boolean = false,
    val hasLibraryDocuments: Boolean = false,
    val framework: BehaviouralFramework = BehaviouralFramework.STAR,
    val targetQuestionCount: Int = 5,
    val sessionId: String? = null,
    val currentQuestionText: String = "",
    val currentQuestionNumber: Int = 1,
    /** Set in loops only. */
    val stage: StageProgress? = null,
    val answerInput: String = "",
    /** System-design stages: one field per outline section (IS4). */
    val outlineInputs: Map<String, String> = emptyMap(),
    /** Coding stages: the code, kept apart from the discussion (IS4). Never run. */
    val codeInput: String = "",
    val hintText: String? = null,
    val hintAvailable: Boolean = false,
    val isRequestingHint: Boolean = false,
    /** Loop stages still being scored in the background (decision 68). */
    val pendingStageEvaluations: Int = 0,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    /** PLAN.md M6 Task 8 (optional): false hides the read-aloud control rather than showing a dead button. */
    val ttsAvailable: Boolean = false,
    val isSpeaking: Boolean = false,
    /** Topics from earlier interviews, weak ones first (P2.4, decision 60). */
    val topicSuggestions: List<com.assistant.domain.learning.adaptive.TopicKnowledge.Suggestion> = emptyList(),
    /** False hides "Answer aloud": no speech recognition model is installed. */
    val voiceAvailable: Boolean = false,
    val voiceState: VoiceState = VoiceState.IDLE,
    val recordingSeconds: Long = 0,
    val hasRecordingConsent: Boolean = false,
    val showConsentDialog: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val liveCoachInInterviews: Boolean = false,
    val activeNudge: LiveNudge? = null,
    /** The spoken answer whose transcript is in the answer field. */
    val answerRecordingId: String? = null
) {
    val selectedLoop: LoopTemplate? get() = loops.firstOrNull { it.id == selectedLoopId }

    /** The key a style is remembered under: the loop id or the mode, as PracticeActivity names sessions. */
    val styleKey: String
        get() = if (setupKind == InterviewSetupKind.LOOP) selectedLoopId else mode.name.lowercase()

    val stageKind: StageKind get() = stage?.kind ?: StageKind.STANDARD

    /** The text submitted for the current question, joined from the stage's fields. */
    val composedAnswer: String
        get() = when (stageKind) {
            StageKind.SYSTEM_DESIGN -> listOf(answerInput.trim(), SystemDesignOutline.join(outlineInputs))
                .filter { it.isNotBlank() }.joinToString("\n\n")
            StageKind.CODING -> CodingAnswer.join(answerInput, codeInput)
            else -> answerInput.trim()
        }

    val canStart: Boolean
        get() = topic.isNotBlank() && (setupKind == InterviewSetupKind.LOOP || selectedPackId.isNotBlank())
}

@HiltViewModel
class InterviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val interviewEngine: InterviewEngine,
    private val evaluateInterviewContentUseCase: EvaluateInterviewContentUseCase,
    private val evaluateCommunicationUseCase: EvaluateCommunicationUseCase,
    private val coachingPackRepository: CoachingPackRepository,
    private val modelRepository: ModelRepository,
    private val knowledgeRepository: com.assistant.domain.knowledge.KnowledgeRepository,
    private val ttsEngine: TtsEngine,
    private val learningRepository: com.assistant.domain.learning.LearningRepository? = null,
    private val evaluationRepository: EvaluationRepository? = null,
    private val interviewPreferences: InterviewPreferencesRepository? = null,
    private val spokenAnswers: SpokenAnswerInput? = null
) : ViewModel() {

    private val initialMode: InterviewMode = savedStateHandle.get<String>("mode")
        ?.let { runCatching { InterviewMode.valueOf(it) }.getOrNull() }
        ?: InterviewMode.TECHNICAL

    /** Set when opened from a recommended loop (P2.5). */
    private val initialLoopId: String? = savedStateHandle.get<String>("loop")?.takeIf { LoopCatalog.byId(it) != null }

    /** Set when opened to continue an unfinished interview (M10 Task 6, SPEC.md H7). */
    private val resumeSessionId: String? = savedStateHandle.get<String>("sessionId")?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(
        InterviewUiState(
            mode = initialMode,
            setupKind = if (initialLoopId != null) InterviewSetupKind.LOOP else InterviewSetupKind.SINGLE,
            selectedLoopId = initialLoopId ?: LoopCatalog.ALL.first().id
        )
    )
    val uiState: StateFlow<InterviewUiState> = _uiState.asStateFlow()

    /** The pack of the current question; in a loop it changes with the stage. */
    private var activePack: CoachingPack? = null

    /**
     * The one chat model never runs two generations at once: every engine and evaluation call
     * takes this lock, so a loop stage scored in the background waits for, or delays, the next
     * question (decision 68).
     */
    private val llmLock = Mutex()

    private var recordingJob: Job? = null
    private var nudgeClearJob: Job? = null

    init {
        viewModelScope.launch {
            val chatModels = modelRepository.getInstalledModelsByRole(ModelRole.CHAT)
            val hasReadyDocuments = knowledgeRepository.observeDocuments().first()
                .any { it.status == com.assistant.domain.knowledge.DocumentStatus.READY }
            val topicSuggestions = learningRepository?.getSkillsFlow()?.first()
                ?.let { com.assistant.domain.learning.adaptive.TopicKnowledge.suggestions(it) }.orEmpty()
            _uiState.update {
                it.copy(
                    hasChatModel = chatModels.isNotEmpty(), ttsAvailable = ttsEngine.available,
                    hasLibraryDocuments = hasReadyDocuments, topicSuggestions = topicSuggestions,
                    voiceAvailable = spokenAnswers?.canTranscribe() == true,
                    hasRecordingConsent = spokenAnswers?.hasConsent() == true,
                    liveCoachInInterviews = interviewPreferences?.liveCoachInInterviews() == true
                )
            }
            loadPacksForMode(initialMode)
            loadRememberedStyle()
            resumeSessionId?.let { resume(it) }
        }
    }

    /**
     * Continues a saved interview at its waiting question. A finished one opens as completed, so the
     * screen offers its report; a missing pack or corrupt state shows an error instead.
     */
    private suspend fun resume(sessionId: String) {
        val result = interviewEngine.resume(sessionId)
        if (result is DomainResult.Failure) {
            _uiState.update { it.copy(errorMessage = result.message) }
            return
        }
        val snapshot = (result as DomainResult.Success).data
        val saved = snapshot.state
        if (saved.phase == InterviewPhase.COMPLETED) {
            _uiState.update { it.copy(sessionId = sessionId, mode = saved.mode, screenPhase = InterviewScreenPhase.COMPLETED) }
            return
        }
        val pack = coachingPackRepository.getPack(saved.packId)
        if (pack == null) {
            _uiState.update { it.copy(errorMessage = "The coaching pack this interview used is no longer installed") }
            return
        }
        activePack = pack
        if (saved.mode != initialMode) loadPacksForMode(saved.mode)
        _uiState.update {
            it.copy(
                sessionId = sessionId,
                setupKind = if (saved.isLoop) InterviewSetupKind.LOOP else InterviewSetupKind.SINGLE,
                selectedLoopId = saved.loopId ?: it.selectedLoopId,
                style = saved.style,
                topic = saved.topic,
                selectedPackId = saved.packId,
                difficulty = saved.difficulty,
                challengeModeEnabled = saved.challengeModeEnabled,
                useLibrary = saved.useLibrary,
                targetQuestionCount = saved.targetQuestionCount
            ).showingQuestion(saved)
        }
    }

    /** The state after [saved] put a question in front of the user. */
    private fun InterviewUiState.showingQuestion(saved: InterviewState): InterviewUiState {
        val current = saved.currentQuestion
        return copy(
            screenPhase = InterviewScreenPhase.ASKING,
            mode = saved.mode,
            framework = saved.framework ?: framework,
            currentQuestionText = current?.questionText.orEmpty(),
            currentQuestionNumber = saved.questions.size,
            stage = if (saved.isLoop) {
                StageProgress(
                    number = saved.stageIndex + 1,
                    count = saved.stages.size,
                    title = saved.currentStage.title,
                    kind = saved.currentStage.kind,
                    questionNumber = saved.questionsInCurrentStage,
                    questionCount = saved.currentStage.questionCount
                )
            } else null,
            hintText = current?.hintText,
            hintAvailable = current != null && hintAllowed(saved.style, current),
            ttsAvailable = ttsEngine.available
        )
    }

    fun toggleUseLibrary(enabled: Boolean) {
        _uiState.update { it.copy(useLibrary = enabled) }
    }

    /** Reads the current question aloud (PLAN.md M6 Task 8, optional). No-op if TTS has no offline voice. */
    fun speakCurrentQuestion() {
        if (!ttsEngine.available) return
        val text = _uiState.value.currentQuestionText
        if (text.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSpeaking = true) }
            try {
                ttsEngine.speak(text)
            } finally {
                _uiState.update { it.copy(isSpeaking = false) }
            }
        }
    }

    fun selectSetupKind(kind: InterviewSetupKind) {
        _uiState.update { it.copy(setupKind = kind) }
        viewModelScope.launch { loadRememberedStyle() }
    }

    fun selectLoop(loopId: String) {
        if (LoopCatalog.byId(loopId) == null) return
        _uiState.update { it.copy(selectedLoopId = loopId) }
        viewModelScope.launch { loadRememberedStyle() }
    }

    fun selectStyle(style: InterviewerStyle?) {
        _uiState.update { it.copy(style = style) }
    }

    private suspend fun loadRememberedStyle() {
        val preferences = interviewPreferences ?: return
        val key = _uiState.value.styleKey
        val style = preferences.styleFor(key)
        _uiState.update { if (it.styleKey == key) it.copy(style = style) else it }
    }

    fun selectMode(mode: InterviewMode) {
        _uiState.update { it.copy(mode = mode) }
        viewModelScope.launch {
            loadPacksForMode(mode)
            loadRememberedStyle()
        }
    }

    private suspend fun loadPacksForMode(mode: InterviewMode) {
        val eligibleIds = PACKS_BY_MODE[mode].orEmpty()
        val installed = coachingPackRepository.getInstalledPacks().first()
        val eligible = installed.filter { it.id in eligibleIds }
        _uiState.update {
            it.copy(
                availablePacks = eligible,
                selectedPackId = eligible.firstOrNull()?.id ?: ""
            )
        }
    }

    fun selectPack(packId: String) {
        _uiState.update { it.copy(selectedPackId = packId) }
    }

    fun updateTopic(text: String) {
        _uiState.update { it.copy(topic = text) }
    }

    fun selectDifficulty(difficulty: InterviewDifficulty) {
        _uiState.update { it.copy(difficulty = difficulty) }
    }

    fun toggleChallengeMode(enabled: Boolean) {
        _uiState.update { it.copy(challengeModeEnabled = enabled) }
    }

    fun selectFramework(framework: BehaviouralFramework) {
        _uiState.update { it.copy(framework = framework) }
    }

    fun selectTargetQuestionCount(count: Int) {
        _uiState.update { it.copy(targetQuestionCount = count) }
    }

    fun toggleLiveCoachInInterviews(enabled: Boolean) {
        _uiState.update { it.copy(liveCoachInInterviews = enabled) }
        viewModelScope.launch { interviewPreferences?.setLiveCoachInInterviews(enabled) }
    }

    fun updateAnswerInput(text: String) {
        _uiState.update { it.copy(answerInput = text) }
    }

    fun updateOutlineSection(section: String, text: String) {
        _uiState.update { it.copy(outlineInputs = it.outlineInputs + (section to text)) }
    }

    fun updateCodeInput(text: String) {
        _uiState.update { it.copy(codeInput = text) }
    }

    fun startInterview() {
        val state = _uiState.value
        if (!state.canStart) {
            _uiState.update { it.copy(errorMessage = "Pick a topic and a pack before starting.") }
            return
        }

        _uiState.update { it.copy(screenPhase = InterviewScreenPhase.STARTING, errorMessage = null) }

        viewModelScope.launch {
            interviewPreferences?.setStyle(state.styleKey, state.style)
            val useLibrary = state.useLibrary && state.hasLibraryDocuments
            val result = if (state.setupKind == InterviewSetupKind.LOOP) {
                val loop = state.selectedLoop ?: return@launch
                llmLock.withLock {
                    interviewEngine.startLoop(
                        loop = loop,
                        focus = state.topic.trim(),
                        difficulty = state.difficulty,
                        challengeModeEnabled = state.challengeModeEnabled,
                        useLibrary = useLibrary,
                        style = state.style
                    )
                }
            } else {
                val pack = coachingPackRepository.getPack(state.selectedPackId)
                if (pack == null) {
                    _uiState.update { it.copy(screenPhase = InterviewScreenPhase.CONFIGURING, errorMessage = "Selected pack is no longer installed") }
                    return@launch
                }
                llmLock.withLock {
                    interviewEngine.start(
                        mode = state.mode,
                        topic = state.topic.trim(),
                        pack = pack,
                        difficulty = state.difficulty,
                        challengeModeEnabled = state.challengeModeEnabled,
                        useLibrary = useLibrary,
                        framework = if (state.mode == InterviewMode.BEHAVIOURAL) state.framework else null,
                        targetQuestionCount = state.targetQuestionCount,
                        style = state.style
                    )
                }
            }

            when (result) {
                is DomainResult.Success -> {
                    val snapshot = result.data
                    activePack = coachingPackRepository.getPack(snapshot.state.packId)
                    // Re-check TTS availability inside showingQuestion: the init-time check could race
                    // the platform TextToSpeech engine's async init callback.
                    _uiState.update {
                        it.copy(sessionId = snapshot.session.id, targetQuestionCount = snapshot.state.targetQuestionCount)
                            .showingQuestion(snapshot.state)
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update { it.copy(screenPhase = InterviewScreenPhase.CONFIGURING, errorMessage = result.message) }
                }
            }
        }
    }

    fun submitAnswer() {
        val state = _uiState.value
        val sessionId = state.sessionId ?: return
        val pack = activePack ?: return
        val answer = state.composedAnswer
        if (answer.isBlank() || state.voiceState != VoiceState.IDLE) return

        _uiState.update { it.copy(screenPhase = InterviewScreenPhase.EVALUATING, statusMessage = "Thinking about your answer...", errorMessage = null) }

        viewModelScope.launch {
            val result = llmLock.withLock {
                interviewEngine.submitAnswer(sessionId, pack, answer, state.answerRecordingId)
            }

            when (result) {
                is DomainResult.Failure -> {
                    _uiState.update { it.copy(screenPhase = InterviewScreenPhase.ASKING, errorMessage = result.message) }
                }
                is DomainResult.Success -> {
                    val snapshot = result.data
                    if (snapshot.state.isLoop) {
                        snapshot.endedStageIndex?.let { scoreStageInBackground(sessionId, snapshot.state, it) }
                    } else {
                        snapshot.justClosedQuestion?.let { closed ->
                            _uiState.update { it.copy(statusMessage = "Scoring content...") }
                            evaluateClosedQuestion(sessionId, pack, closed, snapshot.state)
                        }
                    }
                    showAfterAnswer(snapshot)
                }
            }
        }
    }

    private suspend fun showAfterAnswer(snapshot: InterviewSnapshot) {
        if (snapshot.state.phase == InterviewPhase.COMPLETED) {
            _uiState.update { it.copy(screenPhase = InterviewScreenPhase.COMPLETED).clearedAnswer() }
            return
        }
        if (snapshot.state.packId != activePack?.id) {
            activePack = coachingPackRepository.getPack(snapshot.state.packId)
        }
        _uiState.update { it.showingQuestion(snapshot.state).clearedAnswer().copy(statusMessage = "") }
    }

    private fun InterviewUiState.clearedAnswer() = copy(
        answerInput = "", outlineInputs = emptyMap(), codeInput = "", answerRecordingId = null, activeNudge = null
    )

    /**
     * Scores every answered question of a finished loop stage while the user goes on (decision 68).
     * Questions already scored, for example before a resume, are skipped.
     */
    private fun scoreStageInBackground(sessionId: String, state: InterviewState, stageIndex: Int) {
        val questions = state.questions.filter { it.stageIndex == stageIndex && it.answerTexts.isNotEmpty() }
        if (questions.isEmpty()) return
        _uiState.update { it.copy(pendingStageEvaluations = it.pendingStageEvaluations + 1) }
        viewModelScope.launch {
            try {
                val stage = state.effectiveStages[stageIndex]
                val pack = coachingPackRepository.getPack(stage.packId) ?: return@launch
                for (question in questions) {
                    if (evaluationRepository?.contentAssessmentFor(question) != null) continue
                    evaluateClosedQuestion(sessionId, pack, question, state.atStage(stageIndex))
                }
            } finally {
                _uiState.update { it.copy(pendingStageEvaluations = it.pendingStageEvaluations - 1) }
            }
        }
    }

    /**
     * Runs Call A and Call B on a question once it is fully closed out (ARCHITECTURE.md section 7,
     * decision 12), then feeds the content band back into the engine's difficulty adaptation
     * (F7.7). Communication and content evaluation are independent calls; neither call's result
     * affects the other (P4, F7.9). [stageState] supplies the mode, framework and topic of the
     * stage that asked the question.
     */
    private suspend fun evaluateClosedQuestion(
        sessionId: String,
        pack: CoachingPack,
        closed: InterviewQuestionRecord,
        stageState: InterviewState
    ) {
        val combinedAnswer = closed.answerTexts.joinToString("\n\n").trim()
        if (combinedAnswer.isBlank()) return
        val framework = if (stageState.mode == InterviewMode.BEHAVIOURAL) stageState.framework ?: _uiState.value.framework else null

        val contentCompleted = llmLock.withLock {
            evaluateInterviewContentUseCase.execute(
                InterviewContentEvaluationRequest(
                    question = closed.originalQuestionText,
                    answer = combinedAnswer,
                    pack = pack,
                    turnId = closed.questionTurnId,
                    recordingId = closed.answerRecordingIds.lastOrNull(),
                    sessionId = sessionId,
                    topic = stageState.topic.trim().ifBlank { null }
                )
            ).toList().filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
        }

        if (!stageState.isLoop) _uiState.update { it.copy(statusMessage = "Scoring communication...") }
        val commCompleted = llmLock.withLock {
            evaluateCommunicationUseCase.execute(
                EvaluationRequest(
                    userAnswer = combinedAnswer,
                    turnId = closed.questionTurnId,
                    recordingId = closed.answerRecordingIds.lastOrNull(),
                    sessionId = sessionId,
                    questionOrPrompt = closed.originalQuestionText,
                    behaviouralFramework = framework
                )
            ).toList().filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
        }

        // Scoring can fail validation twice and be legitimately unavailable for this answer
        // (E5/Hard Rule 4: never store unvalidated output) - tell the user plainly rather than
        // silently moving on, so "no score" is never mistaken for "not yet evaluated" (decision 15).
        when {
            contentCompleted == null && commCompleted == null ->
                _uiState.update { it.copy(errorMessage = "Could not score this answer automatically this time (both content and communication scoring failed validation). Moving on to the next question.") }
            contentCompleted == null ->
                _uiState.update { it.copy(errorMessage = "Content scoring was unavailable for this answer (failed validation). Communication scoring succeeded.") }
            commCompleted == null ->
                _uiState.update { it.copy(errorMessage = "Communication scoring was unavailable for this answer (failed validation). Content scoring succeeded.") }
        }

        if (contentCompleted != null && contentCompleted.record.confidence != AssessmentConfidence.LOW) {
            val band = contentCompleted.record.report.dimensions.map { it.band }
                .takeIf { it.isNotEmpty() }
                ?.let { bands -> Math.round(bands.average()).toInt() }
            if (band != null) {
                llmLock.withLock { interviewEngine.applyContentBand(sessionId, band) }
            }
        }
    }

    /** One hint per question, for styles that allow it (IS1). */
    fun requestHint() {
        val state = _uiState.value
        val sessionId = state.sessionId ?: return
        if (!state.hintAvailable || state.isRequestingHint) return
        _uiState.update { it.copy(isRequestingHint = true, errorMessage = null) }
        viewModelScope.launch {
            val result = llmLock.withLock {
                interviewEngine.requestHint(sessionId, state.composedAnswer.ifBlank { null })
            }
            when (result) {
                is DomainResult.Success -> _uiState.update {
                    it.copy(isRequestingHint = false, hintText = result.data.state.currentQuestion?.hintText, hintAvailable = false)
                }
                is DomainResult.Failure -> _uiState.update { it.copy(isRequestingHint = false, errorMessage = result.message) }
            }
        }
    }

    fun endInterviewEarly() {
        val sessionId = _uiState.value.sessionId ?: return
        viewModelScope.launch {
            val result = llmLock.withLock { interviewEngine.endEarly(sessionId) }
            if (result is DomainResult.Success) {
                val snapshot = result.data
                if (snapshot.state.isLoop) {
                    snapshot.endedStageIndex?.let { scoreStageInBackground(sessionId, snapshot.state, it) }
                }
                _uiState.update { it.copy(screenPhase = InterviewScreenPhase.COMPLETED) }
            }
        }
    }

    // --- Answering aloud (P2.5 Task 8) ---

    /** Asks for consent first, then permission (which the screen requests), then records. */
    fun onAnswerAloudTapped(onRequestPermission: () -> Unit) {
        val state = _uiState.value
        when {
            !state.hasRecordingConsent -> _uiState.update { it.copy(showConsentDialog = true) }
            !state.hasAudioPermission -> onRequestPermission()
            else -> startRecording()
        }
    }

    fun grantRecordingConsent(onRequestPermission: () -> Unit) {
        viewModelScope.launch {
            spokenAnswers?.grantConsent()
            _uiState.update { it.copy(hasRecordingConsent = true, showConsentDialog = false) }
            if (_uiState.value.hasAudioPermission) startRecording() else onRequestPermission()
        }
    }

    fun dismissConsent() {
        _uiState.update { it.copy(showConsentDialog = false) }
    }

    fun updatePermissionStatus(isGranted: Boolean) {
        _uiState.update { it.copy(hasAudioPermission = isGranted) }
    }

    fun startRecording() {
        val input = spokenAnswers ?: return
        val state = _uiState.value
        if (state.voiceState != VoiceState.IDLE || state.screenPhase != InterviewScreenPhase.ASKING) return
        if (!state.hasRecordingConsent || !state.hasAudioPermission) return
        _uiState.update { it.copy(voiceState = VoiceState.RECORDING, recordingSeconds = 0, activeNudge = null, errorMessage = null) }
        recordingJob = viewModelScope.launch {
            try {
                input.record(
                    liveCoach = state.liveCoachInInterviews,
                    onNudge = ::showNudge,
                    onElapsedMs = { ms -> _uiState.update { it.copy(recordingSeconds = ms / 1000) } }
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.update { it.copy(voiceState = VoiceState.IDLE, errorMessage = e.message ?: "Recording failed") }
            }
        }
    }

    private fun showNudge(nudge: LiveNudge) {
        _uiState.update { it.copy(activeNudge = nudge) }
        nudgeClearJob?.cancel()
        nudgeClearJob = viewModelScope.launch {
            delay(NUDGE_VISIBLE_MS)
            _uiState.update { if (it.activeNudge == nudge) it.copy(activeNudge = null) else it }
        }
    }

    /** Stops recording and puts the transcript in the answer field for the user to check. */
    fun stopRecordingAndTranscribe() {
        val input = spokenAnswers ?: return
        val sessionId = _uiState.value.sessionId ?: return
        if (_uiState.value.voiceState != VoiceState.RECORDING) return
        _uiState.update { it.copy(voiceState = VoiceState.TRANSCRIBING, activeNudge = null, statusMessage = "Transcribing...") }
        viewModelScope.launch {
            try {
                val recording = input.stop()
                recordingJob?.cancel()
                recordingJob = null
                nudgeClearJob?.cancel()
                // The speech model and the chat model take turns, so wait for any scoring first.
                val result = llmLock.withLock {
                    input.transcribe(recording, sessionId) { step -> _uiState.update { it.copy(statusMessage = step) } }
                }
                _uiState.update {
                    it.copy(
                        voiceState = VoiceState.IDLE,
                        statusMessage = "",
                        answerInput = listOf(it.answerInput.trim(), result.transcript.trim()).filter { t -> t.isNotBlank() }.joinToString(" "),
                        answerRecordingId = result.recordingId,
                        errorMessage = if (result.transcript.isBlank()) "No words were recognised in that recording." else null
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.update { it.copy(voiceState = VoiceState.IDLE, statusMessage = "", errorMessage = "Transcription failed: ${e.message}") }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private companion object {
        const val NUDGE_VISIBLE_MS = 4_000L
    }
}
