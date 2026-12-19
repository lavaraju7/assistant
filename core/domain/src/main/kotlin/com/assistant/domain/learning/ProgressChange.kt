package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
/**
 * 7-day changes in AI ratings (M11 Task 3, SPEC.md S8, decision 30).
 *
 * A change is reported only when the level is established both now and 7 days ago, differs by at
 * least [MIN_CHANGE] band, and the 7 days hold new observations from at least [MIN_NEW_SESSIONS]
 * sessions. Otherwise it is null and nothing is shown. "7 days ago" is rebuilt by re-rating every
 * skill from only the observations that existed then, with the same provisional rule. The session
 * requirement is what stops a single answer creating a change (Hard Rule 6): on an established
 * skill one very different answer can move the weighted level by more than the threshold.
 */
data class ProgressChanges(
    val combined: Double?,
    /** Per focus area, only where a change passes the threshold. */
    val byArea: Map<FocusArea, Double>,
    /** Per established skill, only where a change passes the threshold. */
    val bySkill: Map<String, Double>
)

object ProgressChange {

    const val MIN_CHANGE = 0.3
    const val WINDOW_DAYS = 7
    const val MIN_NEW_SESSIONS = 2

    fun changes(
        preferences: LearningPreferences,
        skills: List<Skill>,
        observations: List<SkillObservation>,
        nowMs: Long
    ): ProgressChanges {
        val cutoff = nowMs - WINDOW_DAYS * ReviewCard.DAY_MS
        val then = skillsAsOf(skills, observations, cutoff)

        val nowOverview = overview(preferences, skills)
        val thenOverview = overview(preferences, then)

        val recent = observations.filter { it.timestamp > cutoff }
        fun enoughNewEvidence(filter: (SkillObservation) -> Boolean) =
            recent.filter(filter).map { it.sessionId }.distinct().size >= MIN_NEW_SESSIONS
        fun inArea(area: FocusArea): (SkillObservation) -> Boolean = { it.skillId in area.dimensions }

        val thenById = then.associateBy { it.id }
        val bySkill = skills.mapNotNull { now ->
            val past = thenById[now.id] ?: return@mapNotNull null
            if (!enoughNewEvidence { it.skillId == now.id }) return@mapNotNull null
            change(now.levelIfEstablished(), past.levelIfEstablished())?.let { now.id to it }
        }.toMap()

        val byArea = FocusArea.entries.mapNotNull { area ->
            if (!enoughNewEvidence(inArea(area))) return@mapNotNull null
            change(nowOverview.forArea(area).level, thenOverview.forArea(area).level)?.let { area to it }
        }.toMap()
        val anyNewEvidence = FocusArea.entries.any { enoughNewEvidence(inArea(it)) }
        return ProgressChanges(
            combined = if (anyNewEvidence) {
                change(
                    (nowOverview.combined as? CombinedProgress.Shown)?.level,
                    (thenOverview.combined as? CombinedProgress.Shown)?.level
                )
            } else null,
            byArea = byArea,
            bySkill = bySkill
        )
    }

    /** Skills whose trend rule says they are improving (last 3 vs the 3 before, ≥ 1 band). */
    fun recentImprovements(skills: List<Skill>, area: FocusArea? = null): List<Skill> =
        skills.filter { it.trend == SkillTrend.IMPROVING && !it.isProvisional }
            .filter { area == null || it.id in area.dimensions }
            .sortedBy { it.name }

    /** Every skill re-rated from the observations made at or before [cutoffMs]. */
    fun skillsAsOf(skills: List<Skill>, observations: List<SkillObservation>, cutoffMs: Long): List<Skill> {
        val byId = observations.filter { it.timestamp <= cutoffMs }.groupBy { it.skillId }
        return skills.map { skill ->
            LearningEngine.computeSkillStatus(skill.id, skill.category, skill.name, byId[skill.id].orEmpty())
        }
    }

    private fun overview(preferences: LearningPreferences, skills: List<Skill>): ProgressOverview =
        ProgressAggregator.overview(preferences, skills, emptyList(), emptyList(), emptyList(), emptyList())

    private fun change(now: Double?, then: Double?): Double? {
        if (now == null || then == null) return null
        val diff = Math.round((now - then) * 100.0) / 100.0
        return diff.takeIf { kotlin.math.abs(it) >= MIN_CHANGE }
    }

    private fun Skill.levelIfEstablished(): Double? = if (isProvisional) null else level
}
