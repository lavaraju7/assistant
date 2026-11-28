package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

/**
 * Measurement confidence level according to F6.8 and ARCHITECTURE.md section 8.1.
 * Drops to LOW when speech duration is under 20s, SNR is low, or recognizer capabilities are missing.
 */
@Serializable
enum class MetricConfidence {
    LOW,
    MEDIUM,
    HIGH
}

/**
 * Every computed speech metric is wrapped in a [Measured] container carrying its value,
 * measurement confidence, and clear, honest limitation statements (F6.8).
 *
 * Never refers to psychological confidence, nervousness, personality, or intelligence (F6.9).
 */
@Serializable
data class Measured<T>(
    val value: T,
    val confidence: MetricConfidence,
    val limitations: List<String> = emptyList()
)
