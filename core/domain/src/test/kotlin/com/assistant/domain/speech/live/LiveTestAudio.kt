package com.assistant.domain.speech.live

import com.assistant.domain.speech.metrics.PitchFrame
import kotlin.math.PI
import kotlin.math.sin

/** Synthetic audio and frames for the live coach tests. */
internal object LiveTestAudio {
    const val RATE = 16_000

    /** A voiced tone of [ms] milliseconds at [hz], loudness shaped by [envelope] (0..1 at time s). */
    fun tone(ms: Int, hz: Double = 150.0, envelope: (Double) -> Double = { 1.0 }): ShortArray {
        val n = RATE * ms / 1000
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            phase += 2 * PI * hz / RATE
            (0.3 * envelope(t) * sin(phase) * 32767).toInt().toShort()
        }
    }

    fun silence(ms: Int) = ShortArray(RATE * ms / 1000)

    /** Feeds [audio] in 100 ms chunks, as the recorder does, all marked [inSpeech]. */
    fun frames(audio: ShortArray, inSpeech: Boolean = true, startMs: Long = 0L): List<AcousticFrame> {
        val analyzer = LiveFrameAnalyzer(RATE)
        val chunk = RATE / 10
        val out = mutableListOf<AcousticFrame>()
        var offset = 0
        while (offset < audio.size) {
            val end = minOf(offset + chunk, audio.size)
            out += analyzer.accept(audio.copyOfRange(offset, end), startMs + offset * 1000L / RATE, inSpeech)
            offset = end
        }
        return out
    }

    /** Plain frames with no pitch, for tests about timing only. */
    fun quietFrames(fromMs: Long, toMs: Long, inSpeech: Boolean) =
        (fromMs until toMs step 10).map { AcousticFrame(it, -60.0, PitchFrame(null, false, 0.9), inSpeech) }
}
