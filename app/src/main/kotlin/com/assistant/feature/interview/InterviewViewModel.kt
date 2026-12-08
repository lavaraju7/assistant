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
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.InterviewContentEvaluationRequest
import com.assistant.domain.interview.BehaviouralFramework
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.interview.InterviewEngine
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.interview.InterviewPhase
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.speech.TtsEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

/** Which packs are offered for each mode (F7.1/F7.2); the three technical packs also cover scenario-based reasoning (F7.3). */
private val PACKS_BY_MODE: Map<InterviewMode, List<String>> = mapOf(
    InterviewMode.TECHNICAL to listOf("pack-technical-interview", "pack-system-design-interview", "pack-senior-engineer-interview"),
    InterviewMode.BEHAVIOURAL to listOf("pack-leadership-communication"),
    InterviewMode.SCENARIO to listOf("pack-technical-interview", "pack-system-design-interview", "pack-senior-engineer-interview")
)

data class InterviewUiState(
    val screenPhase: InterviewScreenPhase = InterviewScreenPhase.CONFIGURING,
    val hasChatModel: Boolean = true,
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
    val answerInput: String = "",
    val statusMessage: String = "",
    val errorMessage: String? = null,
    /** PLAN.md M6 Task 8 (optional): false hides the read-aloud control rather than showing a dead button. */
    val ttsAvailable: Boolean = false,
    val isSpeaking: Boolean = false,
    /** Topics from earlier interviews, weak ones first (P2.4, decision 60). */
    val topicSuggestions: List<com.assistant.domain.learning.adaptive.TopicKnowledge.Suggestion> = emptyList()
)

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
    private val learningRepository: com.assistant.domain.learning.LearningRepository? = null
) : ViewModel() {

    private val initialMode: InterviewMode = savedStateHandle.get<String>("mode")
        ?.let { runCatching { InterviewMode.valueOf(it) }.getOrNull() }
        ?: InterviewMode.TECHNICAL

    /** Set when opened to continue an unfinished interview (M10 Task 6, SPEC.md H7). */
    private val resumeSessionId: String? = savedStateHandle.get<String>("sessionId")?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(InterviewUiState(mode = initialMode))
    val uiState: StateFlow<InterviewUiState> = _uiState.asStateFlow()

    private var activePack: CoachingPack? = null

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
                    hasLibraryDocuments = hasReadyDocuments, topicSuggestions = topicSuggestions
                )
            }
            loadPacksForMode(initialMode)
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
                screenPhase = InterviewScreenPhase.ASKING,
                sessionId = sessionId,
                mode = saved.mode,
                topic = saved.topic,
                selectedPackId = saved.packId,
                difficulty = saved.difficulty,
                challengeModeEnabled = saved.challengeModeEnabled,
                useLibrary = saved.useLibrary,
                framework = saved.framework ?: it.framework,
                targetQuestionCount = saved.targetQuestionCount,
                currentQuestionText = saved.currentQuestion?.questionText.orEmpty(),
                currentQuestionNumber = saved.questions.size,
                ttsAvailable = ttsEngine.available
            )
        }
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

    fun selectMode(mode: InterviewMode) {
        _uiState.update { it.copy(mode = mode) }
        viewModelScope.launch { loadPacksForMode(mode) }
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

    fun updateAnswerInput(text: String) {
        _uiState.update { it.copy(answerInput = text) }
    }

    fun startInterview() {
        val state = _uiState.value
        if (state.selectedPackId.isBlank() || state.topic.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Pick a topic and a pack before starting.") }
            return
        }

        _uiState.update { it.copy(screenPhase = InterviewScreenPhase.STARTING, errorMessage = null) }

        viewModelScope.launch {
            val pack = coachingPackRepository.getPack(state.selectedPackId)
            if (pack == null) {
                _uiState.update { it.copy(screenPhase = InterviewScreenPhase.CONFIGURING, errorMessage = "Selected pack is no longer installed") }
                return@launch
            }
            activePack = pack

            val result = interviewEngine.start(
                mode = state.mode,
                topic = state.topic.trim(),
                pack = pack,
                difficulty = state.difficulty,
                challengeModeEnabled = state.challengeModeEnabled,
                useLibrary = state.useLibrary && state.hasLibraryDocuments,
                framework = if (state.mode == InterviewMode.BEHAVIOURAL) state.framework else null,
                targetQuestionCount = state.targetQuestionCount
            )

            when (result) {
                is DomainResult.Success -> {
                    val snapshot = result.data
                    // Re-check TTS availability: the init-time check could race the platform
                    // TextToSpeech engine's async init callback, but by the time the first
                    // question has finished generating, that init has certainly resolved.
                    _uiState.update {
                        it.copy(
                            screenPhase = InterviewScreenPhase.ASKING,
                            sessionId = snapshot.session.id,
                            currentQuestionText = snapshot.state.currentQuestion?.questionText.orEmpty(),
                            currentQuestionNumber = snapshot.state.questions.size,
                            ttsAvailable = ttsEngine.available
                        )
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
        if (state.answerInput.isBlank()) return

        _uiState.update { it.copy(screenPhase = InterviewScreenPhase.EVALUATING, statusMessage = "Thinking about your answer...", errorMessage = null) }

        viewModelScope.launch {
            val result = interviewEngine.submitAnswer(sessionId, pack, state.answerInput.trim())

            when (result) {
                is DomainResult.Failure -> {
                    _uiState.update { it.copy(screenPhase = InterviewScreenPhase.ASKING, errorMessage = result.message) }
                    return@launch
                }
                is DomainResult.Success -> {
                    val snapshot = result.data
                    val closed = snapshot.justClosedQuestion
                    if (closed != null) {
                        evaluateClosedQuestion(sessionId, pack, closed, state.mode, if (state.mode == InterviewMode.BEHAVIOURAL) state.framework else null)
                    }

                    if (snapshot.state.phase == InterviewPhase.COMPLETED) {
                        _uiState.update { it.copy(screenPhase = InterviewScreenPhase.COMPLETED, answerInput = "") }
                    } else {
                        _uiState.update {
                            it.copy(
                                screenPhase = InterviewScreenPhase.ASKING,
                                currentQuestionText = snapshot.state.currentQuestion?.questionText.orEmpty(),
                                currentQuestionNumber = snapshot.state.questions.size,
                                answerInput = "",
                                statusMessage = ""
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * Runs Call A and Call B on a question once it is fully closed out (ARCHITECTURE.md section 7,
     * decision 12), then feeds the content band back into the engine's difficulty adaptation
     * (F7.7). Communication and content evaluation are independent calls; neither call's result
     * affects the other (P4, F7.9).
     */
    private suspend fun evaluateClosedQuestion(
        sessionId: String,
        pack: CoachingPack,
        closed: com.assistant.domain.interview.InterviewQuestionRecord,
        mode: InterviewMode,
        framework: BehaviouralFramework?
    ) {
        _uiState.update { it.copy(statusMessage = "Scoring content...") }
        val combinedAnswer = closed.answerTexts.joinToString("\n\n").trim()
        if (combinedAnswer.isBlank()) return

        val contentEvents = evaluateInterviewContentUseCase.execute(
            InterviewContentEvaluationRequest(
                question = closed.originalQuestionText,
                answer = combinedAnswer,
                pack = pack,
                turnId = closed.questionTurnId,
                sessionId = sessionId,
                topic = _uiState.value.topic.trim().ifBlank { null }
            )
        ).toList()
        val contentCompleted = contentEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()

        _uiState.update { it.copy(statusMessage = "Scoring communication...") }
        val commEvents = evaluateCommunicationUseCase.execute(
            EvaluationRequest(
                userAnswer = combinedAnswer,
                turnId = closed.questionTurnId,
                sessionId = sessionId,
                questionOrPrompt = closed.originalQuestionText,
                behaviouralFramework = framework
            )
        ).toList()
        val commCompleted = commEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()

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
                interviewEngine.applyContentBand(sessionId, band)
            }
        }
    }

    fun endInterviewEarly() {
        val sessionId = _uiState.value.sessionId ?: return
        viewModelScope.launch {
            val result = interviewEngine.endEarly(sessionId)
            if (result is DomainResult.Success) {
                _uiState.update { it.copy(screenPhase = InterviewScreenPhase.COMPLETED) }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
