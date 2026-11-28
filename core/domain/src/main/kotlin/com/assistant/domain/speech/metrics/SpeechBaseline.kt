package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

/**
 * Metric summary baseline representing user's median and interquartile range (IQR).
 */
@Serializable
data class MetricBaseline(
    val median: Double,
    val iqr: Double,
    val p90: Double? = null,
    val sessionCount: Int
)

/**
 * Personalized speaking baseline built after at least 5 analysed sessions (F6.10).
 *
 * Before a baseline exists, metrics are presented without judgment.
 * When established, observations are phrased relative to the user's personal baseline
 * ("faster than your usual pace"), never against universal speaking norms.
 */
@Serializable
data class SpeechBaseline(
    val sessionCount: Int = 0,
    val overallWpm: MetricBaseline? = null,
    val articulationWpm: MetricBaseline? = null,
    val pauseDurationMs: MetricBaseline? = null,
    val pausesPerMinute: MetricBaseline? = null,
    val fillerRatePer100Words: MetricBaseline? = null,
    val loudnessDbfs: MetricBaseline? = null,
    val pitchHz: MetricBaseline? = null
) {
    val hasEstablishedBaseline: Boolean
        get() = sessionCount >= 5
}
