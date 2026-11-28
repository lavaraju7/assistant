package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

@Serializable
enum class PauseLocation {
    BETWEEN_SENTENCES,
    WITHIN_SENTENCE,
    UNKNOWN
}

@Serializable
enum class PauseClassification {
    NATURAL,
    EMPHASIS_OR_TRANSITION,
    THINKING,
    HESITATION,
    POSSIBLY_UNNECESSARY
}

@Serializable
data class PauseEvent(
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
    val location: PauseLocation,
    val classification: PauseClassification
)

/**
 * Pauses metrics as defined in ARCHITECTURE.md section 8.1 and F6.2, F6.3.
 *
 * A pause is defined as a gap of at least 250 ms between speech segments.
 */
@Serializable
data class PauseMetrics(
    val count: Int,
    val meanDurationMs: Double,
    val maxDurationMs: Long,
    val pausesPerMinute: Double,
    val pauseRatio: Double,
    val betweenSentenceCount: Int,
    val withinSentenceCount: Int,
    val extendedSilenceCount: Int,
    val pauses: List<PauseEvent>
)
