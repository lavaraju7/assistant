package com.assistant.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionType
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.story.StoryExercises
import com.assistant.domain.story.TellingFacts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The history list's filters (DESIGN-SPEC.md 6.6). Baseline tasks are listed apart from practice. */
enum class HistoryFilter { ALL, PRACTICE, CONVERSATION, BASELINE }

/**
 * One past session. [exerciseTitle] is null for a conversation; [durationSec] and [wordsPerMinute]
 * are measured from the audio and null when there is no stored measurement.
 */
data class HistoryEntry(
    val session: Session,
    val exerciseTitle: String?,
    val durationSec: Double? = null,
    val wordsPerMinute: Double? = null
) {
    fun matches(filter: HistoryFilter): Boolean = when (filter) {
        HistoryFilter.ALL -> true
        HistoryFilter.CONVERSATION -> session.type == SessionType.CHAT
        HistoryFilter.BASELINE -> session.type == SessionType.PRACTICE && BaselineTasks.isBaselineId(session.mode)
        HistoryFilter.PRACTICE -> session.type == SessionType.PRACTICE && !BaselineTasks.isBaselineId(session.mode)
    }
}

data class HistoryUiState(
    /** Every session, newest first as stored. */
    val entries: List<HistoryEntry> = emptyList(),
    val filter: HistoryFilter = HistoryFilter.ALL,
    val isLoading: Boolean = true,
    /** Recordings with AI feedback; a practice session without it offers to get it (PLAN.md U2c). */
    val recordingsWithFeedback: Set<String> = emptySet(),
    /** The entry waiting for "delete?" to be answered. */
    val pendingDelete: HistoryEntry? = null
) {
    val shown: List<HistoryEntry> get() = entries.filter { it.matches(filter) }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val evaluationRepository: EvaluationRepository,
    private val recordingRepository: RecordingRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                sessionRepository.getAllSessions(),
                evaluationRepository.observeAssessedRecordingIds()
            ) { sessions, assessed -> sessions.map { entryOf(it) } to assessed }
                .collect { (entries, assessed) ->
                    _uiState.update { it.copy(entries = entries, isLoading = false, recordingsWithFeedback = assessed) }
                }
        }
    }

    private suspend fun entryOf(session: Session): HistoryEntry {
        if (session.type != SessionType.PRACTICE) return HistoryEntry(session, exerciseTitle = null)
        val title = exerciseTitles[session.mode] ?: session.mode.replace('_', ' ')
        val facts = try {
            PracticeSessions.recordingIdFor(session.id)
                ?.let { recordingRepository.getSpeechReport(it) }
                ?.let(TellingFacts::from)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // One unreadable measurement must not hide the history.
            null
        }
        return HistoryEntry(session, title, facts?.durationSec, facts?.wordsPerMinute)
    }

    fun selectFilter(filter: HistoryFilter) = _uiState.update { it.copy(filter = filter) }

    fun askDelete(entry: HistoryEntry) = _uiState.update { it.copy(pendingDelete = entry) }

    fun cancelDelete() = _uiState.update { it.copy(pendingDelete = null) }

    /** Removes the session and, for a practice recording, its audio: the dialog promises both. */
    fun confirmDelete() {
        val entry = _uiState.value.pendingDelete ?: return
        _uiState.update { it.copy(pendingDelete = null) }
        viewModelScope.launch {
            PracticeSessions.recordingIdFor(entry.session.id)?.let { recordingRepository.deleteRecording(it) }
            sessionRepository.deleteSession(entry.session.id)
        }
    }

    private companion object {
        val exerciseTitles: Map<String, String> =
            (PracticeExercise.BUILT_IN_EXERCISES + BaselineTasks.EXERCISES + StoryExercises.TELLINGS)
                .associate { it.id to it.title }
    }
}
