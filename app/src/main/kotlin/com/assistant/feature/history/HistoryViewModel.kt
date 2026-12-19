package com.assistant.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val sessions: List<Session> = emptyList(),
    val isLoading: Boolean = true,
    /** Recordings with AI feedback; a practice session without it offers to get it (PLAN.md U2c). */
    val recordingsWithFeedback: Set<String> = emptySet()
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val evaluationRepository: EvaluationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                sessionRepository.getAllSessions(),
                evaluationRepository.observeAssessedRecordingIds()
            ) { sessions, assessed ->
                HistoryUiState(sessions = sessions, isLoading = false, recordingsWithFeedback = assessed)
            }.collect { _uiState.value = it }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            sessionRepository.deleteSession(sessionId)
        }
    }
}
