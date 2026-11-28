package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

@Serializable
enum class IntonationSlope {
    RISING,
    FALLING,
    FLAT
}

@Serializable
data class SentenceIntonation(
    val sentenceIndex: Int,
    val sentenceText: String,
    val endMs: Long,
    val slopeHzPerSec: Double,
    val label: IntonationSlope
)

/**
 * Acoustic speech metrics as defined in ARCHITECTURE.md section 8.1 and F6.6.
 *
 * Phone microphones are uncalibrated, so loudness is only comparable within a session
 * and against your own history on the same device.
 */
@Serializable
data class AcousticMetrics(
    val pitch: PitchMetrics?,
    val loudness: LoudnessMetrics,
    val rhythmMeanDurationMs: Double,
    val rhythmDurationCv: Double,
    val sentenceIntonations: List<SentenceIntonation>
)
