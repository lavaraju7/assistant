package com.assistant.feature.recordings

import com.assistant.domain.common.AppDispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.RetentionSummary
import com.assistant.domain.speech.SpeechSettingsRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecordingStorageUiState(
    val recordings: List<RecordingItem> = emptyList(),
    val totalStorageBytes: Long = 0L,
    val currentlyPlayingId: String? = null,
    val playbackState: PlaybackState = PlaybackState(),
    val isLoading: Boolean = true,
    /** Recordings with AI feedback; the rest offer to get it without recording again (PLAN.md U2c). */
    val recordingsWithFeedback: Set<String> = emptySet(),
    /** What is kept and for how long, under the retention choice (PLAN.md U5d). Null until the choice is read. */
    val retention: RetentionSummary? = null
)

@HiltViewModel
class RecordingStorageViewModel @Inject constructor(
    private val recordingRepository: RecordingRepository,
    private val audioPlayer: AudioPlayer,
    private val dispatchers: AppDispatchers,
    private val evaluationRepository: EvaluationRepository,
    /** Also removes takes that never became a recording, so "delete all" leaves no audio behind (U2e-4). */
    private val pendingAnalyses: com.assistant.speech.PendingAnalysisStore? = null,
    private val speechSettings: SpeechSettingsRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecordingStorageUiState())
    val uiState: StateFlow<RecordingStorageUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val policy = speechSettings?.audioRetentionPolicy ?: flowOf(null)
            combine(recordingRepository.observeAllRecordings(), policy) { list, retention -> list to retention }
                .collect { (list, retention) ->
                    val totalBytes = list.sumOf { it.fileSizeBytes }
                    _uiState.update {
                        it.copy(
                            recordings = list,
                            totalStorageBytes = totalBytes,
                            retention = retention?.let { choice -> RetentionSummary.of(choice, list) },
                            isLoading = false
                        )
                    }
                }
        }

        viewModelScope.launch {
            evaluationRepository.observeAssessedRecordingIds().collect { ids ->
                _uiState.update { it.copy(recordingsWithFeedback = ids) }
            }
        }

        viewModelScope.launch {
            audioPlayer.state.collect { playerState ->
                _uiState.update { it.copy(playbackState = playerState) }
                if (playerState.status == PlaybackStatus.COMPLETED || playerState.status == PlaybackStatus.IDLE) {
                    _uiState.update { it.copy(currentlyPlayingId = null) }
                }
            }
        }
    }

    fun playRecording(recording: RecordingItem) {
        viewModelScope.launch {
            if (_uiState.value.currentlyPlayingId == recording.id) {
                if (_uiState.value.playbackState.status == PlaybackStatus.PLAYING) {
                    audioPlayer.pause()
                } else if (_uiState.value.playbackState.status == PlaybackStatus.PAUSED) {
                    audioPlayer.play()
                } else {
                    audioPlayer.prepare(recording.filePath)
                    audioPlayer.play()
                }
            } else {
                audioPlayer.stop()
                _uiState.update { it.copy(currentlyPlayingId = recording.id) }
                audioPlayer.prepare(recording.filePath)
                audioPlayer.play()
            }
        }
    }

    fun pausePlayback() {
        viewModelScope.launch {
            audioPlayer.pause()
        }
    }

    fun stopPlayback() {
        viewModelScope.launch {
            audioPlayer.stop()
            _uiState.update { it.copy(currentlyPlayingId = null) }
        }
    }

    fun seekTo(positionMs: Long) {
        viewModelScope.launch {
            audioPlayer.seekTo(positionMs)
        }
    }

    fun deleteRecording(id: String) {
        viewModelScope.launch {
            if (_uiState.value.currentlyPlayingId == id) {
                audioPlayer.stop()
                _uiState.update { it.copy(currentlyPlayingId = null) }
            }
            recordingRepository.deleteRecording(id)
        }
    }

    fun deleteAllRecordings() {
        viewModelScope.launch {
            audioPlayer.stop()
            _uiState.update { it.copy(currentlyPlayingId = null) }
            recordingRepository.deleteAllRecordings()
            pendingAnalyses?.deleteUnsavedTakes()
        }
    }

    override fun onCleared() {
        super.onCleared()
        // viewModelScope is already cancelled here, so a launch on it never runs (F17). On the
        // main thread Main.immediate runs the release synchronously; NonCancellable lets it finish.
        CoroutineScope(dispatchers.main.immediate + NonCancellable).launch {
            audioPlayer.release()
        }
    }
}
