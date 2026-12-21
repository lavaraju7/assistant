package com.assistant.feature.conversation

import com.assistant.domain.model.activeModelFor
import com.assistant.domain.profile.ProfilePreferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.session.ChatStreamEvent
import com.assistant.domain.session.ChatSummaries
import com.assistant.domain.session.ChatSummary
import com.assistant.domain.session.TurnRole
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.domain.session.SessionOrchestrator
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.Turn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationUiState(
    val session: Session? = null,
    val turns: List<Turn> = emptyList(),
    val currentStreamingText: String = "",
    val isGenerating: Boolean = false,
    val error: String? = null,
    val hasChatModel: Boolean = true,
    val activeModelName: String? = null,
    val isDebugPromptVisible: Boolean = false,
    val debugPrompt: String? = null,
    val isStopped: Boolean = false,
    val citedChunksByTurnId: Map<String, Map<Int, com.assistant.domain.knowledge.DocumentChunk>> = emptyMap(),
    /** The end-of-chat summary while it is open. */
    val summary: ChatSummary? = null
) {
    /** An old interview session (SPEC.md CC3): its transcript is shown, nothing can be added. */
    val isReadOnly: Boolean get() = session?.type == SessionType.INTERVIEW
}

@HiltViewModel
class ConversationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionOrchestrator: SessionOrchestrator,
    private val sessionRepository: SessionRepository,
    private val modelRepository: ModelRepository,
    private val profileRepository: UserProfileRepository,
    private val evaluationRepository: EvaluationRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConversationUiState())
    val uiState: StateFlow<ConversationUiState> = _uiState.asStateFlow()

    private var generationJob: Job? = null
    private var turnsJob: Job? = null

    init {
        val sessionIdArg: String? = savedStateHandle.get<String>("sessionId")
        initSession(sessionIdArg)
        checkChatModel()
    }

    private fun checkChatModel() {
        viewModelScope.launch {
            modelRepository.getInstalledModels().collect { models ->
                val chatModel = activeModelFor(ModelRole.CHAT, models)
                _uiState.update {
                    it.copy(
                        hasChatModel = chatModel != null,
                        activeModelName = chatModel?.displayName
                    )
                }
            }
        }
    }

    fun initSession(sessionId: String?) {
        viewModelScope.launch {
            val session = if (!sessionId.isNullOrBlank()) {
                sessionRepository.getSession(sessionId) ?: sessionOrchestrator.createSession()
            } else {
                sessionOrchestrator.createSession()
            }
            _uiState.update { it.copy(session = session) }
            observeTurns(session.id)
        }
    }

    private fun observeTurns(sessionId: String) {
        turnsJob?.cancel()
        turnsJob = viewModelScope.launch {
            sessionOrchestrator.getSessionTurns(sessionId).collect { turnsList ->
                _uiState.update { it.copy(turns = turnsList) }
            }
        }
    }

    private suspend fun getGenerationSettings(): Pair<Float, Int> {
        val profile = profileRepository.getProfile()
        val settings = ProfilePreferences.generationSettings(profile?.preferencesJson.orEmpty())
        return Pair(settings.temperature, settings.contextLength)
    }

    fun sendMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isBlank() || _uiState.value.isGenerating || _uiState.value.isReadOnly) return

        val currentSession = _uiState.value.session ?: return

        generationJob?.cancel()
        _uiState.update {
            it.copy(
                isGenerating = true,
                currentStreamingText = "",
                error = null,
                isStopped = false
            )
        }

        generationJob = viewModelScope.launch {
            val (temperature, contextLength) = getGenerationSettings()
            sessionOrchestrator.sendMessage(
                session = currentSession,
                userText = trimmed,
                sampling = Sampling(temperature = temperature),
                contextTokens = contextLength
            ).collect { event ->
                handleStreamEvent(event)
            }
        }
    }

    fun stopGeneration() {
        if (_uiState.value.isGenerating) {
            generationJob?.cancel()
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    currentStreamingText = "",
                    isStopped = true,
                    debugPrompt = sessionOrchestrator.lastAssembledDebugPrompt
                )
            }
        }
    }

    fun retryLastTurn() {
        if (_uiState.value.isGenerating || _uiState.value.isReadOnly) return
        val currentSession = _uiState.value.session ?: return

        generationJob?.cancel()
        _uiState.update {
            it.copy(
                isGenerating = true,
                currentStreamingText = "",
                error = null,
                isStopped = false
            )
        }

        generationJob = viewModelScope.launch {
            val (temperature, contextLength) = getGenerationSettings()
            sessionOrchestrator.retryLastTurn(
                session = currentSession,
                sampling = Sampling(temperature = temperature),
                contextTokens = contextLength
            ).collect { event ->
                handleStreamEvent(event)
            }
        }
    }

    fun startNewChat() {
        stopGeneration()
        viewModelScope.launch {
            val newSession = sessionOrchestrator.createSession()
            _uiState.update {
                ConversationUiState(
                    session = newSession,
                    hasChatModel = it.hasChatModel,
                    activeModelName = it.activeModelName
                )
            }
            observeTurns(newSession.id)
        }
    }

    private fun handleStreamEvent(event: ChatStreamEvent) {
        when (event) {
            is ChatStreamEvent.Token -> {
                _uiState.update { it.copy(currentStreamingText = event.fullText) }
            }
            is ChatStreamEvent.Finished -> {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        currentStreamingText = "",
                        debugPrompt = sessionOrchestrator.lastAssembledDebugPrompt,
                        citedChunksByTurnId = if (event.citedChunks.isNotEmpty()) {
                            it.citedChunksByTurnId + (event.assistantTurn.id to event.citedChunks)
                        } else {
                            it.citedChunksByTurnId
                        }
                    )
                }
            }
            is ChatStreamEvent.Cancelled -> {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        currentStreamingText = "",
                        isStopped = true,
                        debugPrompt = sessionOrchestrator.lastAssembledDebugPrompt
                    )
                }
            }
            is ChatStreamEvent.Error -> {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        currentStreamingText = "",
                        error = event.message,
                        debugPrompt = sessionOrchestrator.lastAssembledDebugPrompt
                    )
                }
            }
        }
    }

    fun showSummary() {
        val turns = _uiState.value.turns
        viewModelScope.launch {
            val ratings = turns.filter { it.role == TurnRole.USER }
                .flatMap { evaluationRepository?.getAssessmentsForTurn(it.id).orEmpty() }
            _uiState.update { it.copy(summary = ChatSummaries.of(turns, ratings)) }
        }
    }

    fun hideSummary() {
        _uiState.update { it.copy(summary = null) }
    }

    fun showDebugPrompt() {
        _uiState.update {
            it.copy(
                isDebugPromptVisible = true,
                debugPrompt = sessionOrchestrator.lastAssembledDebugPrompt
            )
        }
    }

    fun hideDebugPrompt() {
        _uiState.update { it.copy(isDebugPromptVisible = false) }
    }
}
