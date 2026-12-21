package com.assistant.domain.profile

import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.MetricConfidence

/**
 * The user's own aims for pace and filler words (decision 119). The defaults are starting
 * hypotheses, not a definition of good speaking (decision 102): many clear speakers sit outside
 * them, so the user can move them. The plan and the four-week measure use these values; the
 * baseline's wider limits (decision 93) stay fixed, because they decide what counts as a weakness.
 */
data class SpeakingTargets(
    val paceMinWpm: Double = DEFAULT_PACE_MIN,
    val paceMaxWpm: Double = DEFAULT_PACE_MAX,
    val fillersMaxPer100Words: Double = DEFAULT_FILLERS_MAX
) {
    val isDefault: Boolean get() = this == DEFAULT

    /** Inside the allowed ranges, with the pace range at least [MIN_PACE_SPAN] wide. */
    val isValid: Boolean
        get() = paceMinWpm in PACE_LIMITS && paceMaxWpm in PACE_LIMITS &&
            paceMaxWpm - paceMinWpm >= MIN_PACE_SPAN && fillersMaxPer100Words in FILLER_LIMITS

    companion object {
        const val DEFAULT_PACE_MIN = 120.0
        const val DEFAULT_PACE_MAX = 160.0
        const val DEFAULT_FILLERS_MAX = 3.0
        val DEFAULT = SpeakingTargets()

        val PACE_LIMITS = 80.0..220.0
        const val MIN_PACE_SPAN = 10.0
        val FILLER_LIMITS = 0.5..10.0

        /** The nearest valid targets: values clamped to the limits and the pace span kept open. */
        fun coerced(paceMin: Double, paceMax: Double, fillersMax: Double): SpeakingTargets {
            val min = paceMin.coerceIn(PACE_LIMITS.start, PACE_LIMITS.endInclusive - MIN_PACE_SPAN)
            val max = paceMax.coerceIn(min + MIN_PACE_SPAN, PACE_LIMITS.endInclusive)
            return SpeakingTargets(min, max, fillersMax.coerceIn(FILLER_LIMITS))
        }
    }
}

/** The user's usual pace and filler rate, as a reference when choosing targets. Measured, never a judgement. */
data class UsualSpeaking(val medianWpm: Double, val medianFillersPer100Words: Double, val recordings: Int)

object UsualSpeakingRule {
    /** Fewer recordings than this say too little about what is usual. */
    const val MIN_RECORDINGS = 5
    const val MAX_RECORDINGS = 10

    /**
     * Medians of the latest [MAX_RECORDINGS] measured recordings (pace above zero), oldest first in
     * [paceAndFillers]; null below [MIN_RECORDINGS].
     */
    fun of(paceAndFillers: List<Pair<Double, Double>>): UsualSpeaking? {
        val usable = paceAndFillers.filter { it.first > 0 }.takeLast(MAX_RECORDINGS)
        if (usable.size < MIN_RECORDINGS) return null
        return UsualSpeaking(median(usable.map { it.first }), median(usable.map { it.second }), usable.size)
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}

/** [UsualSpeakingRule] over the stored recordings, oldest first; a low-confidence pace is left out. */
suspend fun RecordingRepository.usualSpeaking(): UsualSpeaking? = UsualSpeakingRule.of(
    getAllRecordings().sortedBy { it.createdAt }.mapNotNull { item ->
        getSpeechReport(item.id)
            ?.takeIf { it.pace.confidence != MetricConfidence.LOW }
            ?.let { it.pace.value.overallWpm to it.fluency.value.fillersPer100Words }
    }
)
