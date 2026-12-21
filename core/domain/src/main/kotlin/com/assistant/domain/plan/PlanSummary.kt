package com.assistant.domain.plan

/**
 * How the weakness plan stands, in counts, for the top of the plan screen. All of it is read from
 * the current plan and the "since your last practice" comparison; the weekly plan itself is rebuilt
 * each time and never stored, so there is no earlier plan to compare it with.
 *
 * @property met objectives mastered since the baseline, out of [total] found.
 * @property open objectives being worked on now; [waiting] more are queued behind them.
 * @property improved objectives that moved toward their target since the last practice day.
 * @property slipped objectives that moved away from it.
 */
data class PlanSummary(
    val total: Int,
    val met: Int,
    val open: Int,
    val waiting: Int,
    val improved: Int,
    val slipped: Int
) {
    /** True when a comparison with the last practice day exists to report on. */
    val hasChangeReport: Boolean get() = improved + slipped > 0

    companion object {
        fun of(plan: WeaknessPlan, since: SinceLastPractice?): PlanSummary = PlanSummary(
            total = plan.all.size + plan.waiting,
            met = plan.mastered.size,
            open = plan.open.size,
            waiting = plan.waiting,
            improved = since?.changes.orEmpty().count { it.direction == ChangeDirection.IMPROVED },
            slipped = since?.changes.orEmpty().count { it.direction == ChangeDirection.SLIPPED }
        )
    }
}
