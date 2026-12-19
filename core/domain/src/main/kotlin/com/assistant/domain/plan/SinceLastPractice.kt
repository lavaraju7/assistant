package com.assistant.domain.plan

import com.assistant.domain.practice.PracticeActivity

enum class ChangeDirection { IMPROVED, SLIPPED }

/** An item whose current value moved toward or away from its target since before the last practice day (WP5). */
data class ItemChange(val item: WeaknessItem, val previous: Double, val direction: ChangeDirection)

/**
 * The "since your last practice" card (PLAN.md P3.4, WP5), from stored data only. [skipped] is what
 * was planned for yesterday and not done; it is empty when nothing was planned or the user has
 * never practised. A change is reported only when both the earlier and the current value exist
 * (so at least three recordings or an established skill each) and the move exceeds a fixed margin.
 */
data class SinceLastPractice(
    val lastPracticeAt: Long?,
    val changes: List<ItemChange>,
    val skipped: List<PracticeActivity>
) {
    val isEmpty: Boolean get() = lastPracticeAt == null

    companion object {
        /** Compares each item's current value with its value before the last practice day. */
        fun changes(now: WeaknessPlan, before: WeaknessPlan?): List<ItemChange> {
            before ?: return emptyList()
            val earlier = before.all.associateBy { it.key }
            return now.all.mapNotNull { item ->
                val previous = earlier[item.key]?.current ?: return@mapNotNull null
                val current = item.current ?: return@mapNotNull null
                val margin = when (item.kind) {
                    ItemKind.FILLERS -> WeaknessTargets.CHANGE_MARGIN_FILLERS
                    ItemKind.PACE -> WeaknessTargets.CHANGE_MARGIN_PACE
                    ItemKind.AI_SKILL -> WeaknessTargets.CHANGE_MARGIN_AI
                }
                val moved = item.target.distance(previous) - item.target.distance(current)
                when {
                    moved > margin -> ItemChange(item, previous, ChangeDirection.IMPROVED)
                    moved < -margin -> ItemChange(item, previous, ChangeDirection.SLIPPED)
                    else -> null
                }
            }
        }
    }
}
