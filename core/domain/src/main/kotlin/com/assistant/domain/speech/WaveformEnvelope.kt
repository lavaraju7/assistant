package com.assistant.domain.speech

import kotlin.math.abs

/**
 * Peak envelope of a recording for the replay waveform (P2.1 Task 4, decision 39).
 *
 * Splits the samples into [bucketCount] equal buckets and returns each bucket's peak absolute
 * amplitude, scaled so the loudest bucket is 1.0. It is a picture of loudness over time, not a
 * measurement: it is never shown as a number (Hard Rule 5). Computed when replay opens; not stored.
 */
object WaveformEnvelope {

    fun compute(pcm: ShortArray, bucketCount: Int): FloatArray {
        require(bucketCount > 0) { "bucketCount must be positive" }
        if (pcm.isEmpty()) return FloatArray(bucketCount)

        val peaks = FloatArray(bucketCount)
        for (b in 0 until bucketCount) {
            val from = (b.toLong() * pcm.size / bucketCount).toInt()
            val to = ((b + 1).toLong() * pcm.size / bucketCount).toInt()
            var peak = 0
            for (i in from until to) {
                // abs(Short.MIN_VALUE) overflows a Short but not an Int.
                val v = abs(pcm[i].toInt())
                if (v > peak) peak = v
            }
            peaks[b] = peak.toFloat()
        }

        val max = peaks.maxOrNull() ?: 0f
        if (max == 0f) return peaks
        for (b in peaks.indices) peaks[b] = peaks[b] / max
        return peaks
    }
}
