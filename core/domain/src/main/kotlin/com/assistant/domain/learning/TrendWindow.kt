package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea

/**
 * The period Progress shows trends and counts for (DESIGN-SPEC.md 6.5): the last [days] days, or
 * everything when [days] is null. Ratings themselves are not period-bound: one answer never changes
 * a rating (Hard Rule 6), so only the charted values and the counts change with the period.
 */
object TrendWindow {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** The first moment inside the period ending at [nowMs], or null for all time. */
    fun since(nowMs: Long, days: Int?): Long? {
        if (days == null) return null
        require(days > 0) { "days must be positive" }
        return nowMs - days * DAY_MS
    }

    /** The items made at or after [sinceMs], in their order; all of them when [sinceMs] is null. */
    fun <T> within(items: List<T>, sinceMs: Long?, timeOf: (T) -> Long): List<T> =
        if (sinceMs == null) items else items.filter { timeOf(it) >= sinceMs }

    /** Sessions with at least one AI review of an area's skills, per area, since [sinceMs]. */
    fun reviewedSessionsByArea(skills: List<Skill>, observations: List<SkillObservation>, sinceMs: Long?): Map<FocusArea, Int> {
        val inPeriod = within(observations, sinceMs) { it.timestamp }
        return FocusArea.entries.associateWith { area ->
            val ids = ProgressAggregator.skillsFor(area, skills).map { it.id }.toSet()
            inPeriod.filter { it.skillId in ids }.map { it.sessionId }.distinct().size
        }
    }
}
