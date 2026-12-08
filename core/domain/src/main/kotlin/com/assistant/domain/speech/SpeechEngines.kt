package com.assistant.domain.speech

import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AudioRecorder {
    fun start(target: RecordingTarget): Flow<AudioFrame>
    suspend fun pause()
    suspend fun resume()
    suspend fun stop(): RecordingInfo
}

data class AudioFrame(
    val samples: ShortArray,
    val sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
    val timestampMs: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as AudioFrame
        if (!samples.contentEquals(other.samples)) return false
        if (sampleRate != other.sampleRate) return false
        if (timestampMs != other.timestampMs) return false
        return true
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + timestampMs.hashCode()
        return result
    }
}

data class RecordingTarget(
    val id: String,
    val outputUri: String
)

data class RecordingInfo(
    val id: String,
    val durationMs: Long,
    val sampleCount: Long,
    val uri: String
)

interface VadEngine {
    fun segments(pcm: Flow<AudioFrame>): Flow<SpeechSegment>

    /**
     * Live use (P2.3): each recorder chunk with the VAD's "speaking now" flag after it. The flag
     * stays on until a 250 ms gap, the pause threshold, so a run of `false` is a real pause.
     */
    fun activity(pcm: Flow<AudioFrame>): Flow<VadActivity>
}

/** A recorder chunk and whether the VAD hears speech at its end (P2.3). */
data class VadActivity(val frame: AudioFrame, val isSpeech: Boolean)

data class SpeechSegment(
    val startMs: Long,
    val endMs: Long,
    val isSpeech: Boolean
)

interface AsrEngine {
    val isLoaded: Boolean
        get() = false
    val loadedModel: InstalledModel?
        get() = null
    suspend fun load(model: InstalledModel): LoadResult
    suspend fun transcribe(pcm: ShortArray, offsetMs: Long = 0L): AsrResult
    suspend fun unload()
    val capabilities: AsrCapabilities
}

data class AsrCapabilities(
    val wordTimestamps: Boolean,
    val confidence: Boolean,
    val punctuation: Boolean,
    val keepsFillers: Boolean
)

data class AsrWord(
    val word: String,
    val startMs: Long,
    val endMs: Long,
    val confidence: Float? = null
)

data class AsrResult(
    val text: String,
    val words: List<AsrWord>
)

interface TtsEngine {
    suspend fun speak(text: String)
    fun stop()
    val available: Boolean
}

interface AudioPlayer {
    val state: StateFlow<PlaybackState>
    suspend fun prepare(sourceUri: String)
    suspend fun play()
    suspend fun pause()
    suspend fun seekTo(positionMs: Long)
    suspend fun stop()
    suspend fun release()
}

data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null
)

enum class PlaybackStatus {
    IDLE,
    PREPARING,
    PLAYING,
    PAUSED,
    COMPLETED,
    ERROR
}
