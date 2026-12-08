package com.assistant.domain.speech

/**
 * The audio format every part of speech handling uses (PRAGMA_FINDINGS S6): the recorder captures
 * it, and the VAD, ASR and alignment models all require it. Recording headers store the rate, but
 * since every model needs exactly this rate it is not read back.
 */
object SpeechAudio {
    const val SAMPLE_RATE_HZ = 16_000
    const val CHANNELS = 1

    /** Duration of [sampleCount] mono samples, in milliseconds. */
    fun durationMs(sampleCount: Long): Long = sampleCount * 1000L / SAMPLE_RATE_HZ
}
