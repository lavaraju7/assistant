package com.assistant.domain.lens

import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.RhythmMetrics

/** What the app can say about one tendency today (PLAN.md P3.3, NL4 and NL5). */
sealed interface TendencyStatus {
    /**
     * Measured rhythm over [recordings] recordings. Never flagged: published ranges depend on how
     * they were measured, so the user's own value and trend are shown instead (decision 99).
     * [earlierNpvi] and [recentNpvi] are medians of the older and newer half, from 4 recordings.
     */
    data class RhythmChecked(
        val medianNpvi: Double,
        val medianVowelPercent: Double,
        val recordings: Int,
        val confidence: MetricConfidence,
        val earlierNpvi: Double?,
        val recentNpvi: Double?
    ) : TendencyStatus

    /**
     * Read-aloud results pooled over [attempts] readings. [mayAffectUnderstanding] is true when
     * under [LensReportBuilder.READ_ALOUD_HEARD_SHARE] of the target words were heard as written.
     */
    data class ReadAloudChecked(
        val heardShare: Double,
        val targetWords: Int,
        val attempts: Int,
        val mayAffectUnderstanding: Boolean,
        val oftenNotHeard: List<String>
    ) : TendencyStatus

    /**
     * AI opinion: the established levels of the related skills. [mayRelate] is true when one is
     * under [LensReportBuilder.AI_HINT_LEVEL]. A hypothesis, never a finding.
     */
    data class AiHint(val levels: Map<String, Double>, val mayRelate: Boolean) : TendencyStatus

    /** The check exists but has [have] of the [need] pieces of evidence it needs. */
    data class NotEnoughData(val have: Int, val need: Int) : TendencyStatus

    data object ExplainedOnly : TendencyStatus
}

data class LensItem(val tendency: LanguageTendency, val status: TendencyStatus)

data class LensReport(val profile: LanguageProfile, val items: List<LensItem>)

/** Everything stored that the lens reads; oldest first. */
data class LensEvidence(
    val rhythm: List<Measured<RhythmMetrics>>,
    val readAloud: Map<String, List<ReadAloudResult>>,
    val skills: List<Skill>
)

/**
 * Builds the lens from stored evidence (SPEC.md CC8, CC9). Pure: it reads values and applies
 * fixed rules. Nothing here changes a skill (Hard Rule 6) and nothing is ever decided from a
 * single recording.
 */
object LensReportBuilder {
    const val MIN_RECORDINGS = 2
    const val MAX_RHYTHM_RECORDINGS = 10
    const val TREND_RECORDINGS = 4
    const val READ_ALOUD_HEARD_SHARE = 0.6
    const val AI_HINT_LEVEL = 3.5

    fun build(profile: LanguageProfile, evidence: LensEvidence): LensReport =
        LensReport(profile, profile.tendencies.map { LensItem(it, statusOf(it, evidence)) })

    private fun statusOf(tendency: LanguageTendency, evidence: LensEvidence): TendencyStatus = when (tendency.check) {
        TendencyCheck.RHYTHM -> rhythm(evidence.rhythm.takeLast(MAX_RHYTHM_RECORDINGS))
        TendencyCheck.READ_ALOUD -> readAloud(evidence.readAloud[tendency.readAloudId].orEmpty())
        TendencyCheck.AI_LANGUAGE -> aiHint(tendency.relatedDimensions, evidence.skills)
        TendencyCheck.EXPLAINED_ONLY -> TendencyStatus.ExplainedOnly
    }

    private fun rhythm(reports: List<Measured<RhythmMetrics>>): TendencyStatus {
        if (reports.size < MIN_RECORDINGS) return TendencyStatus.NotEnoughData(reports.size, MIN_RECORDINGS)
        val npvi = reports.map { it.value.vowelNpvi }
        val trend = reports.size >= TREND_RECORDINGS
        val half = reports.size / 2
        return TendencyStatus.RhythmChecked(
            medianNpvi = median(npvi),
            medianVowelPercent = median(reports.map { it.value.vowelPercent }),
            recordings = reports.size,
            // Medium only when every recording used was medium; never high (CC9).
            confidence = if (reports.all { it.confidence >= MetricConfidence.MEDIUM }) MetricConfidence.MEDIUM else MetricConfidence.LOW,
            earlierNpvi = if (trend) median(npvi.take(half)) else null,
            recentNpvi = if (trend) median(npvi.drop(reports.size - half)) else null
        )
    }

    private fun readAloud(results: List<ReadAloudResult>): TendencyStatus {
        val usable = results.filter { it.targetCount > 0 }
        if (usable.size < MIN_RECORDINGS) return TendencyStatus.NotEnoughData(usable.size, MIN_RECORDINGS)
        val targets = usable.sumOf { it.targetCount }
        val heard = usable.sumOf { it.heardCount }
        val share = heard.toDouble() / targets
        val often = usable.flatMap { it.notHeard.distinct() }.groupingBy { it }.eachCount()
            .filterValues { it >= MIN_RECORDINGS }
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(5).map { it.key }
        return TendencyStatus.ReadAloudChecked(share, targets, usable.size, share < READ_ALOUD_HEARD_SHARE, often)
    }

    private fun aiHint(dimensions: List<String>, skills: List<Skill>): TendencyStatus {
        val levels = skills
            .filter { it.category == SkillCategory.COMMUNICATION && it.id in dimensions && !it.isProvisional }
            .mapNotNull { skill -> skill.level?.let { skill.id to it } }
            .toMap()
        if (levels.isEmpty()) return TendencyStatus.NotEnoughData(0, 1)
        return TendencyStatus.AiHint(levels, levels.values.any { it < AI_HINT_LEVEL })
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}
