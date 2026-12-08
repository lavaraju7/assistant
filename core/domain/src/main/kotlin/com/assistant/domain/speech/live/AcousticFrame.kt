package com.assistant.domain.speech.live

import com.assistant.domain.speech.SpeechAudio
import com.assistant.domain.speech.metrics.PitchFrame
import com.assistant.domain.speech.metrics.RmsLoudnessEstimator
import com.assistant.domain.speech.metrics.YinPitchEstimator

/** One 10 ms analysis step: loudness and pitch of the 40 ms window starting at [timeMs]. */
data class AcousticFrame(
    val timeMs: Long,
    val dbfs: Double,
    val pitch: PitchFrame,
    val inSpeech: Boolean
)

/**
 * Turns recorder chunks into the same 10 ms frames the offline analysis uses (40 ms window,
 * 10 ms hop, YIN pitch and RMS loudness), so live and offline detectors see identical input.
 * Keeps the tail of each chunk so windows that span two chunks are not lost.
 *
 * Not thread-safe: one instance per recording, fed from one coroutine.
 */
class LiveFrameAnalyzer(private val sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ) {
    private val yin = YinPitchEstimator(sampleRate = sampleRate)
    private val rms = RmsLoudnessEstimator(sampleRate = sampleRate)
    private val window = yin.frameSize
    private val hop = yin.hopSize
    private val hopMs = 1_000L * hop / sampleRate

    private var buffer = FloatArray(0)
    private var bufferStartMs = -1L

    /**
     * Adds a chunk recorded at [startMs] and returns every frame whose window is now complete.
     * [inSpeech] is the VAD's "speaking now" flag for this chunk.
     */
    fun accept(samples: ShortArray, startMs: Long, inSpeech: Boolean): List<AcousticFrame> {
        if (bufferStartMs < 0) bufferStartMs = startMs
        val joined = FloatArray(buffer.size + samples.size)
        buffer.copyInto(joined)
        for (i in samples.indices) joined[buffer.size + i] = samples[i] / 32768.0f

        val frames = mutableListOf<AcousticFrame>()
        var offset = 0
        while (offset + window <= joined.size) {
            frames += AcousticFrame(
                timeMs = bufferStartMs + offset / hop * hopMs,
                dbfs = rms.rmsToDbfs(rms.computeFrameRms(joined, offset, window)),
                pitch = yin.estimateFrame(joined, offset),
                inSpeech = inSpeech
            )
            offset += hop
        }
        buffer = joined.copyOfRange(offset, joined.size)
        bufferStartMs += offset / hop * hopMs
        return frames
    }
}
