package com.assistant.domain.lens

import com.assistant.domain.speech.metrics.MetricConfidence

/** What the evidence says about a possible first-language influence. Never "yes", only "possibly". */
enum class PossibleInfluence {
    /** The evidence is consistent with the pattern. A possibility, not a finding. */
    POSSIBLE,

    /** Checked, and the evidence does not point to the pattern at the moment. */
    NOT_INDICATED,

    /** Shown for the user's own reference; the app has no basis to judge it (rhythm: decision 99). */
    NOT_JUDGED,

    /** Not enough evidence yet, or the app does not check this pattern. */
    UNKNOWN
}

/** Why the confidence is what it is, so the screen can say it plainly. */
enum class ConfidenceReason {
    /** The read-aloud check is a proxy, not validated on Indian English speech (P3.3 leftover 2). */
    UNVALIDATED_PROXY,

    /** AI-judged skill levels joined to a profile hypothesis: opinion on opinion. */
    AI_OPINION,

    /** The rhythm measurement's own quality, capped at medium (CC9). */
    MEASUREMENT_QUALITY,

    /** Nothing to be confident about yet. */
    NO_EVIDENCE
}

/**
 * One lens pattern presented as four separate parts (P3.3 presentation, decision 118): a possible
 * influence, the evidence observed ([status]), a confidence with its reason, and a suggested
 * exercise. Nothing here is ever a verdict about how the user sounds.
 */
data class LensFinding(
    val item: LensItem,
    val influence: PossibleInfluence,
    /** Null when there is no evidence to be confident about. Never [MetricConfidence.HIGH]. */
    val confidence: MetricConfidence?,
    val confidenceReason: ConfidenceReason,
    val suggestedExercise: String,
    /** A read-aloud exercise id when the suggestion can be practised in the app. */
    val readAloudId: String?
) {
    val status: TendencyStatus get() = item.status
}

object LensFindings {

    fun of(item: LensItem): LensFinding {
        val (influence, confidence, reason) = when (val status = item.status) {
            // Low until the proxy is validated on real Indian English recordings, however many readings.
            is TendencyStatus.ReadAloudChecked -> Triple(
                if (status.mayAffectUnderstanding) PossibleInfluence.POSSIBLE else PossibleInfluence.NOT_INDICATED,
                MetricConfidence.LOW,
                ConfidenceReason.UNVALIDATED_PROXY
            )
            is TendencyStatus.AiHint -> Triple(
                if (status.mayRelate) PossibleInfluence.POSSIBLE else PossibleInfluence.NOT_INDICATED,
                MetricConfidence.LOW,
                ConfidenceReason.AI_OPINION
            )
            is TendencyStatus.RhythmChecked -> Triple(
                PossibleInfluence.NOT_JUDGED,
                minOf(status.confidence, MetricConfidence.MEDIUM),
                ConfidenceReason.MEASUREMENT_QUALITY
            )
            is TendencyStatus.NotEnoughData, TendencyStatus.ExplainedOnly ->
                Triple(PossibleInfluence.UNKNOWN, null, ConfidenceReason.NO_EVIDENCE)
        }
        return LensFinding(
            item = item,
            influence = influence,
            confidence = confidence,
            confidenceReason = reason,
            suggestedExercise = item.tendency.drill,
            readAloudId = item.tendency.readAloudId
        )
    }

    /** Patterns with a possible influence first, then the rest in profile order. */
    fun of(report: LensReport): List<LensFinding> =
        report.items.map(::of).sortedBy { if (it.influence == PossibleInfluence.POSSIBLE) 0 else 1 }
}
