package com.assistant.domain.plan

import com.assistant.domain.baseline.BaselineReport
import com.assistant.domain.baseline.MeasuredWeaknessKind
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.SpeechReport
import java.time.Instant
import java.time.ZoneId

/** A stored speech report with the time its recording was made. */
data class TimedReport(val createdAt: Long, val report: SpeechReport)

/** Everything stored that the plan reads. */
data class PlanEvidence(
    val recordings: List<TimedReport>,
    val skills: List<Skill>,
    val observations: List<SkillObservation>
) {
    /** The evidence as it stood before [cutoffMs]. */
    fun before(cutoffMs: Long): PlanEvidence = copy(
        recordings = recordings.filter { it.createdAt < cutoffMs },
        observations = observations.filter { it.timestamp < cutoffMs }
    )
}

/**
 * Builds the weakness plan from the latest baseline and what has been recorded since (PLAN.md P3.4,
 * WP1–WP3). Pure and deterministic. Only recordings and observations after the baseline count, so
 * the baseline's own recordings never master an item. One recording or one assessment never moves
 * an item (Hard Rule 6): a measured value needs [WeaknessTargets.RECORDINGS_FOR_CURRENT]
 * recordings, mastery needs separate days, and an AI-judged item moves only with the established
 * skill level.
 */
object WeaknessPlanBuilder {

    fun build(
        report: BaselineReport.Ready?,
        evidence: PlanEvidence,
        zone: ZoneId,
        targets: SpeakingTargets = SpeakingTargets.DEFAULT
    ): WeaknessPlan? {
        report ?: return null
        val since = evidence.recordings
            .filter { it.createdAt > report.completedAt }
            .filter { it.report.pace.confidence != MetricConfidence.LOW }
            .sortedBy { it.createdAt }

        val measured = report.measured.map { weakness ->
            val fillers = weakness.kind == MeasuredWeaknessKind.FILLER_WORDS
            if (fillers) {
                measuredItem("fillers", ItemKind.FILLERS, weakness.value, WeaknessTargets.fillersOf(targets), since, zone) {
                    it.fluency.value.fillersPer100Words
                }
            } else {
                measuredItem("pace", ItemKind.PACE, weakness.value, WeaknessTargets.paceOf(targets), since.filter { it.report.pace.value.overallWpm > 0 }, zone) {
                    it.pace.value.overallWpm
                }
            }
        }
        val dismissed = evidence.skills.filter { it.isDismissed }.map { it.id }.toSet()
        val ai = report.aiJudged.filter { it.dimensionKey !in dismissed }.map { weakness ->
            aiItem(weakness.dimensionKey, weakness.meanBand, evidence, report.completedAt)
        }

        val (mastered, notMastered) = (measured + ai).partition { it.status == ItemStatus.MASTERED }
        return WeaknessPlan(
            baselineCompletedAt = report.completedAt,
            open = notMastered.take(WeaknessTargets.MAX_OPEN),
            waiting = (notMastered.size - WeaknessTargets.MAX_OPEN).coerceAtLeast(0),
            mastered = mastered
        )
    }

    private fun measuredItem(
        key: String,
        kind: ItemKind,
        baseline: Double,
        target: TargetRange,
        recordings: List<TimedReport>,
        zone: ZoneId,
        metric: (SpeechReport) -> Double
    ): WeaknessItem {
        val values = recordings.map { it.createdAt to metric(it.report) }
        val current = if (values.size >= WeaknessTargets.RECORDINGS_FOR_CURRENT) {
            median(values.takeLast(WeaknessTargets.RECORDINGS_FOR_CURRENT).map { it.second })
        } else {
            null
        }
        // Mastered: the target met on each of the last few separate days that have a recording.
        val dayMedians = values.groupBy({ Instant.ofEpochMilli(it.first).atZone(zone).toLocalDate() }, { it.second })
            .toSortedMap().values.map { median(it) }
        val mastered = current != null && dayMedians.size >= WeaknessTargets.MASTERY_DAYS &&
            dayMedians.takeLast(WeaknessTargets.MASTERY_DAYS).all { it in target }
        return WeaknessItem(
            key, kind, null, baseline, target, current, values.size,
            status = statusOf(current, target, mastered)
        )
    }

    private fun aiItem(dimensionKey: String, baseline: Double, evidence: PlanEvidence, baselineAt: Long): WeaknessItem {
        val target = WeaknessTargets.AI_SKILL
        val skill = evidence.skills.firstOrNull { it.id == dimensionKey && !it.isProvisional && it.level != null }
        val current = skill?.level
        val since = evidence.observations.filter { it.skillId == dimensionKey && it.timestamp > baselineAt }
        val sessionMeans = since.groupBy { it.sessionId }.values
            .sortedBy { observations -> observations.maxOf { it.timestamp } }
            .map { observations -> observations.map { it.score }.average() }
        val mastered = current != null && current in target && sessionMeans.size >= WeaknessTargets.AI_MASTERY_SESSIONS &&
            sessionMeans.takeLast(WeaknessTargets.AI_MASTERY_SESSIONS).all { it in target }
        return WeaknessItem(
            "ai:$dimensionKey", ItemKind.AI_SKILL, dimensionKey, baseline, target, current, since.size,
            status = statusOf(current, target, mastered)
        )
    }

    private fun statusOf(current: Double?, target: TargetRange, mastered: Boolean): ItemStatus = when {
        mastered -> ItemStatus.MASTERED
        current != null && current in target -> ItemStatus.REACHED
        else -> ItemStatus.IN_PROGRESS
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}
