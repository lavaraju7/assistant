package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

@Serializable
enum class ObservationKind {
    POSITIVE,
    IMPROVEMENT_AREA,
    INFO
}

/**
 * Timestamped observation or feedback item generated from speech analysis (F6.7).
 *
 * Rules (F6.9 & Hard Rule 7):
 * Never refers to psychological confidence, nervousness, personality, intelligence, or honesty.
 */
@Serializable
data class SpeechObservation(
    val startMs: Long,
    val endMs: Long,
    val kind: ObservationKind,
    val metricKey: String,
    val text: String
)

/**
 * Complete speech intelligence report containing deterministic metrics,
 * measurement confidences, limitations, timestamped observations, and feedback (F6.7).
 */
@Serializable
data class SpeechReport(
    val pace: Measured<PaceMetrics>,
    val pauses: Measured<PauseMetrics>,
    val fluency: Measured<FluencyMetrics>,
    val acoustics: Measured<AcousticMetrics>,
    val observations: List<SpeechObservation>,
    val positives: List<String>,
    val improvementAreas: List<String>,
    val metricsVersion: Int = 1
)
