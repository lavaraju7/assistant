package com.assistant.domain.speech.live

import com.assistant.domain.speech.SpeechAudio

/**
 * One recording's live coach (P2.3): recorder chunks in, at most one nudge out per chunk.
 * Joins [LiveFrameAnalyzer], [LiveSpeechTracker] and [LiveCoachPolicy]; holds no Android types.
 * Fed from one coroutine only.
 */
class LiveCoachSession(
    level: LiveCoachLevel,
    personalRateThreshold: Double?,
    sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ
) {
    private val analyzer = LiveFrameAnalyzer(sampleRate)
    private val tracker = LiveSpeechTracker()
    private val policy = LiveCoachPolicy(level, personalRateThreshold)

    /** Every nudge shown so far, for the report (LC7). */
    val nudges: List<LiveNudge> get() = policy.nudges

    fun accept(samples: ShortArray, startMs: Long, isSpeech: Boolean): LiveNudge? {
        val frames = analyzer.accept(samples, startMs, isSpeech)
        if (frames.isEmpty()) return null
        return policy.evaluate(tracker.accept(frames))
    }
}
