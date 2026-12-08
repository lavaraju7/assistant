package com.assistant.feature.replay

import kotlinx.coroutines.CancellationException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.DeliveryTimeline
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.WaveformEnvelope
import com.assistant.engine.speech.audio.AudioStorageCipher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Why replay cannot show something; the screen maps it to resource text. */
enum class ReplayProblem { NOT_FOUND, AUDIO_DELETED, AUDIO_UNREADABLE }

data class ReplayUiState(
    val isLoading: Boolean = true,
    val timeline: DeliveryTimeline? = null,
    /** Peak per bucket, 0–1; null when there is no audio to draw (DR5). */
    val envelope: FloatArray? = null,
    val canPlay: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val problem: ReplayProblem? = null
)

/**
 * Delivery replay for one recording (P2.1 Task 6, SPEC section 11). Builds the timeline from the
 * stored transcript and speech report, draws the waveform from the decrypted audio, and drives the
 * shared player. With the audio gone it still shows transcript and markers (DR5).
 */
@HiltViewModel
class ReplayViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val recordingRepository: RecordingRepository,
    private val audioPlayer: AudioPlayer,
    private val audioCipher: AudioStorageCipher
) : ViewModel() {

    /** Replaced in tests. */
    var workDispatcher: CoroutineDispatcher = Dispatchers.Default

    private val recordingId: String? = savedStateHandle["recordingId"]

    private val _uiState = MutableStateFlow(ReplayUiState())
    val uiState: StateFlow<ReplayUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            audioPlayer.state.collect { p ->
                _uiState.update {
                    it.copy(
                        isPlaying = p.status == PlaybackStatus.PLAYING,
                        positionMs = if (p.status == PlaybackStatus.COMPLETED) 0L else p.currentPositionMs
                    )
                }
            }
        }
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val id = recordingId
            val recording = id?.let { recordingRepository.getRecording(it) }
            val report = id?.let { recordingRepository.getSpeechReport(it) }
            if (recording == null || report == null) {
                _uiState.update { it.copy(isLoading = false, problem = ReplayProblem.NOT_FOUND) }
                return@launch
            }

            val timeline = DeliveryTimeline.build(
                durationMs = recording.durationMs,
                words = recordingRepository.getTranscriptWords(recording.id),
                pauses = report.pauses.value.pauses,
                disfluencies = report.fluency.value.items,
                wordTimingEstimated = report.wordTimingEstimated,
                possibleFillers = report.possibleFillers,
                alignedWordShare = report.alignedWordShare,
                liveNudges = report.liveNudges
            )

            val file = recording.filePath.takeIf { it.isNotBlank() }?.let(::File)
            if (file == null || !file.exists()) {
                _uiState.update {
                    it.copy(isLoading = false, timeline = timeline, problem = ReplayProblem.AUDIO_DELETED)
                }
                return@launch
            }

            val envelope = try {
                withContext(workDispatcher) {
                    WaveformEnvelope.compute(audioCipher.decryptToShortArray(file), ENVELOPE_BUCKETS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (envelope == null) {
                _uiState.update {
                    it.copy(isLoading = false, timeline = timeline, problem = ReplayProblem.AUDIO_UNREADABLE)
                }
                return@launch
            }

            audioPlayer.prepare(file.absolutePath)
            _uiState.update { it.copy(isLoading = false, timeline = timeline, envelope = envelope, canPlay = true) }
        }
    }

    fun togglePlay() {
        if (!_uiState.value.canPlay) return
        viewModelScope.launch {
            if (_uiState.value.isPlaying) audioPlayer.pause() else audioPlayer.play()
        }
    }

    /** Seeks to [positionMs] (a tapped word, pause, filler or waveform point; DR2, DR3). */
    fun seekTo(positionMs: Long) {
        if (!_uiState.value.canPlay) return
        val duration = _uiState.value.timeline?.durationMs ?: return
        val target = positionMs.coerceIn(0L, duration)
        _uiState.update { it.copy(positionMs = target) }
        viewModelScope.launch { audioPlayer.seekTo(target) }
    }

    /**
     * Called by the screen when it leaves composition. The player is shared, so it must stop
     * here; `onCleared` is too late, as `viewModelScope` is already cancelled by then.
     */
    fun stopPlayback() {
        if (!_uiState.value.canPlay) return
        viewModelScope.launch { runCatching { audioPlayer.stop() } }
    }

    companion object {
        const val ENVELOPE_BUCKETS = 160
    }
}
