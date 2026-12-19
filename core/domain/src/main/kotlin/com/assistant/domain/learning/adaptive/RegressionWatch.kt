package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.speech.metrics.SpeechReport

/** An AI-judged skill whose last 3 observations average at least a band below the 3 before. */
data class SkillSlip(val skillId: String, val skillName: String, val recentMean: Double, val earlierMean: Double)

/** Measured speech metrics with a direction the app already treats as worse (higher). */
enum class SlipMetric { FILLERS_PER_100_WORDS, PAUSES_PER_MINUTE }

/** A measured metric whose recent median lies beyond the user's own earlier range (F6.10). */
data class MeasuredSlip(val metric: SlipMetric, val recentMedian: Double, val earlierUpperQuartile: Double, val earlierRecordings: Int)

/** Recent slips, AI-judged and measured kept apart (SPEC AL2, Hard Rule 5). */
data class RecentSlips(val aiJudged: List<SkillSlip>, val measured: List<MeasuredSlip>) {
    val isEmpty: Boolean get() = aiJudged.isEmpty() && measured.isEmpty()
}

/**
 * Recent slips (P2.4 Task 4). Skills: the existing trend rule (ARCHITECTURE 11, `REGRESSING`),
 * established skills only. Speech: the median of the last [RECENT] recordings is above the upper
 * quartile of all earlier ones, which need at least [MIN_EARLIER] (the baseline rule). Only
 * metrics where the app already treats higher as worse are checked; pace has no better direction.
 */
object RegressionWatch {
    const val RECENT = 3
    const val MIN_EARLIER = 5

    /** @param reportsOldestFirst speech reports in recording order. */
    fun find(skills: List<Skill>, observations: List<SkillObservation>, reportsOldestFirst: List<SpeechReport>): RecentSlips {
        val bySkill = observations.groupBy { it.skillId }
        val ai = skills
            .filter { !it.isDismissed && !it.isProvisional && it.trend == SkillTrend.REGRESSING && it.category != SkillCategory.SPEECH }
            .mapNotNull { skill ->
                val scores = bySkill[skill.id].orEmpty().sortedBy { it.timestamp }.map { it.score }
                if (scores.size < 2 * RECENT) return@mapNotNull null
                SkillSlip(
                    skill.id, skill.name,
                    recentMean = scores.takeLast(RECENT).average(),
                    earlierMean = scores.dropLast(RECENT).takeLast(RECENT).average()
                )
            }
            .sortedBy { it.skillId }

        val measured = SlipMetric.entries.mapNotNull { metric ->
            val values = reportsOldestFirst.map { valueOf(metric, it) }.filter { it >= 0.0 }
            if (values.size < RECENT + MIN_EARLIER) return@mapNotNull null
            val earlier = values.dropLast(RECENT).sorted()
            val q3 = median(earlier.subList((earlier.size + 1) / 2, earlier.size))
            val recent = median(values.takeLast(RECENT).sorted())
            if (recent > q3) MeasuredSlip(metric, recent, q3, earlier.size) else null
        }
        return RecentSlips(ai, measured)
    }

    private fun valueOf(metric: SlipMetric, report: SpeechReport): Double = when (metric) {
        SlipMetric.FILLERS_PER_100_WORDS -> report.fluency.value.fillersPer100Words
        SlipMetric.PAUSES_PER_MINUTE -> report.pauses.value.pausesPerMinute
    }

    private fun median(sorted: List<Double>): Double =
        if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
}
