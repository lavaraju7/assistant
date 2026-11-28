package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

@Serializable
enum class DisfluencyType {
    FILLER_UNAMBIGUOUS,
    FILLER_CONTEXT_DEPENDENT,
    REPETITION,
    RESTART
}

@Serializable
data class DisfluencyItem(
    val type: DisfluencyType,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val isDefinite: Boolean = true
)

/**
 * Speech fluency metrics as defined in ARCHITECTURE.md section 8.1 and F6.4, F6.5.
 */
@Serializable
data class FluencyMetrics(
    val fillersCount: Int,
    val possibleFillersCount: Int,
    val repetitionsCount: Int,
    val restartsCount: Int,
    val fillersPerMinute: Double,
    val fillersPer100Words: Double,
    val items: List<DisfluencyItem>
)
