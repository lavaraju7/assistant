package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.live.LiveNudge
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
    val metricsVersion: Int = 1,
    /**
     * True when word times were spread over each chunk by the app because the recogniser gave
     * none (Whisper); replay then labels timing as approximate (DR4, decision 40). Defaults to
     * true so reports stored before P2.1, all from Whisper, are treated cautiously.
     */
    val wordTimingEstimated: Boolean = true,
    /**
     * Share of words (0–1) whose times came from forced alignment (P2.2, AS1); null when the
     * speech-timing model was not used. The rest were interpolated.
     */
    val alignedWordShare: Double? = null,
    /** Held, flat voiced sounds that may be "um"/"uh" the transcript dropped; low confidence (AS3). */
    val possibleFillers: List<PossibleFiller> = emptyList(),
    /** Runs of speech between pauses (AS4); null in reports made before P2.2. */
    val breathGroups: Measured<BreathGroupMetrics>? = null,
    /** Per-sentence pitch range and flat-pitch stretches (AS5); null in reports made before P2.2. */
    val pitchDetail: Measured<PitchDetailMetrics>? = null,
    /**
     * 90th percentile of this recording's 10 s syllable rate (P2.3, decision 49), the input to
     * the user's own "faster than usual" threshold. Null for short recordings and older reports.
     */
    val syllableRateP90: Double? = null,
    /** Live coach nudges shown while recording (P2.3, LC7); empty when none or before P2.3. */
    val liveNudges: List<LiveNudge> = emptyList(),
    /**
     * Rhythm from the speech-timing model's phone times (P3.3, SPEC.md CC9); null when that model
     * was not used, too few vowels were timed, or the report is older than version 3.
     */
    val rhythm: Measured<RhythmMetrics>? = null
)
