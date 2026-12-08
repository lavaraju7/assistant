package com.assistant.domain.speech.live

/**
 * Live pace proxy (P2.3, decision 49): syllables per second of speech over a sliding window.
 *
 * There is no live word count, so syllable nuclei are counted instead: peaks of the smoothed
 * loudness envelope in voiced speech frames, at least [minPeakGapMs] apart, rising at least
 * [minDipDb] above the lowest point since the previous peak. The number is only ever compared
 * with the same estimate from the user's own recordings (F6.10), never shown as words per
 * minute and never compared with a universal rate.
 */
class SyllableRateEstimator(
    private val windowMs: Long = 10_000L,
    private val minSpeechMs: Long = 3_000L,
    private val minPeakGapMs: Long = 100L,
    private val minDipDb: Double = 2.0,
    private val smoothingFrames: Int = 5,
    private val hopMs: Long = 10L
) {
    private val recentDb = ArrayDeque<Double>()
    private val peakTimes = ArrayDeque<Long>()
    private val speechFrameTimes = ArrayDeque<Long>()

    private var prev2: Double? = null
    private var prev1: Double? = null
    private var prev1Frame: AcousticFrame? = null
    private var dipSincePeak = Double.MAX_VALUE
    private var lastPeakMs = Long.MIN_VALUE / 2

    fun accept(frame: AcousticFrame) {
        recentDb.addLast(frame.dbfs)
        if (recentDb.size > smoothingFrames) recentDb.removeFirst()
        val smoothed = recentDb.average()

        val p1 = prev1
        val p2 = prev2
        val f1 = prev1Frame
        if (p1 != null && p2 != null && f1 != null) {
            val isPeak = p1 > p2 && p1 >= smoothed
            if (isPeak && f1.inSpeech && f1.pitch.isVoiced &&
                f1.timeMs - lastPeakMs >= minPeakGapMs && p1 - dipSincePeak >= minDipDb
            ) {
                peakTimes.addLast(f1.timeMs)
                lastPeakMs = f1.timeMs
                dipSincePeak = p1
            }
        }
        dipSincePeak = minOf(dipSincePeak, smoothed)
        prev2 = p1
        prev1 = smoothed
        prev1Frame = frame

        if (frame.inSpeech) speechFrameTimes.addLast(frame.timeMs)
        val cutoff = frame.timeMs - windowMs
        while (peakTimes.isNotEmpty() && peakTimes.first() <= cutoff) peakTimes.removeFirst()
        while (speechFrameTimes.isNotEmpty() && speechFrameTimes.first() <= cutoff) speechFrameTimes.removeFirst()
    }

    /** Syllables per second of speech in the window, or null with under [minSpeechMs] of speech. */
    fun rate(): Double? {
        val speechMs = speechFrameTimes.size * hopMs
        if (speechMs < minSpeechMs) return null
        return peakTimes.size / (speechMs / 1_000.0)
    }

    companion object {
        /** Fewest one-second samples for a recording's own 90th percentile. */
        const val MIN_SAMPLES = 5

        /**
         * The recording's 90th-percentile windowed rate, sampled once a second, for the personal
         * baseline (decision 49). Null when the recording has too little speech.
         */
        fun p90Of(frames: List<AcousticFrame>): Double? {
            val estimator = SyllableRateEstimator()
            val samples = mutableListOf<Double>()
            var nextSampleMs = Long.MIN_VALUE
            for (frame in frames) {
                estimator.accept(frame)
                if (frame.timeMs >= nextSampleMs) {
                    estimator.rate()?.let { samples += it }
                    nextSampleMs = frame.timeMs + 1_000L
                }
            }
            if (samples.size < MIN_SAMPLES) return null
            val sorted = samples.sorted()
            return sorted[((sorted.size - 1) * 0.9).toInt()]
        }

        /**
         * The personal "faster than usual" threshold: the median of the most recent recordings'
         * 90th percentiles, once at least [minRecordings] have one (LC4). Otherwise null.
         */
        fun personalThreshold(recordingP90s: List<Double>, minRecordings: Int = 5, maxRecordings: Int = 20): Double? {
            val recent = recordingP90s.takeLast(maxRecordings)
            if (recent.size < minRecordings) return null
            val sorted = recent.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }
    }
}
