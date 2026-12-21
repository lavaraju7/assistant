package com.assistant.feature.home

import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.plan.WeaknessItem
import com.assistant.domain.plan.WeaknessPlan
import com.assistant.domain.practice.PracticeActivity
import com.assistant.ui.components.Change
import com.assistant.ui.components.PracticeKind

/** Home's three states (DESIGN-SPEC.md 6.1), plus loading. */
enum class HomeStage {
    LOADING,

    /** A. The first baseline is not finished: the starting point is the main action. */
    BASELINE,

    /** B. The plan is running: today's recommendation is the main action. */
    PLAN,

    /** C. Today's planned practice is done: a quiet completion, then one suggestion. */
    DONE
}

/** What comes after "Done for today", taken from the plan, never a fixed string. */
sealed interface NextSuggestion {
    val activity: PracticeActivity

    data class RevisionDue(override val activity: PracticeActivity) : NextSuggestion
    data class Tomorrow(override val activity: PracticeActivity) : NextSuggestion
    data class Optional(override val activity: PracticeActivity) : NextSuggestion
}

/** The practice that finished today, and its measured pace if there is a recording of it. */
data class TodayCompletion(
    val activity: PracticeActivity,
    val recordingId: String?,
    /** Measured pace of today's take; null when it was not measured. */
    val paceWpm: Double?,
    /** How the pace moved since the last comparable attempt, against the user's target. */
    val paceChange: Change?
)

/** One card under "Upcoming practice". [tomorrow] marks a pick from tomorrow's plan. */
data class UpcomingItem(val item: PlannedItem, val tomorrow: Boolean)

object HomeStages {

    /** At most this many cards under "Upcoming practice". */
    const val MAX_UPCOMING = 3

    /**
     * The tag on an "Upcoming practice" card. Until the first baseline is done nothing is ranked
     * for the person (DESIGN-SPEC.md 6.1), so every card is optional then rather than recommended.
     */
    fun kindOf(stage: HomeStage, reason: RecommendationReason?): PracticeKind =
        if (stage == HomeStage.BASELINE) PracticeKind.Optional else PracticeKind.of(null, reason)

    fun of(state: HomeUiState): HomeStage = when {
        state.isLoading -> HomeStage.LOADING
        !state.baseline.hasCompletedRound -> HomeStage.BASELINE
        !state.restDay && state.todayPlan?.isComplete == true -> HomeStage.DONE
        else -> HomeStage.PLAN
    }

    /**
     * The weekly objective for state B: the open plan item today's pick serves, otherwise the first
     * open item. [served] is true only when the pick really trains it, so the linking words are true.
     */
    fun objectiveOf(plan: WeaknessPlan?, recommendation: RecommendationResult?): Pair<WeaknessItem, Boolean>? {
        val open = plan?.open.orEmpty()
        if (open.isEmpty()) return null
        val reason = (recommendation as? RecommendationResult.Recommended)?.recommendation?.reason
        val served = (reason as? RecommendationReason.PlanItem)?.let { r -> open.firstOrNull { it.key == r.itemKey } }
        return if (served != null) served to true else open.first() to false
    }

    /**
     * The one suggestion in state C: a due review first, then tomorrow's first pick, then whatever
     * the ranker would offer now as optional extra practice. Null when there is nothing to suggest.
     */
    fun suggestionOf(recommendation: RecommendationResult?, tomorrow: PlanDay?): NextSuggestion? {
        val pick = (recommendation as? RecommendationResult.Recommended)?.recommendation
        if (pick != null && pick.reason is RecommendationReason.ReviewDue) return NextSuggestion.RevisionDue(pick.activity)
        tomorrow?.items?.firstOrNull()?.let { return NextSuggestion.Tomorrow(it.activity) }
        return pick?.let { NextSuggestion.Optional(it.activity) }
    }

    /**
     * Today's planned items not done yet, without the one the main card already offers, then
     * tomorrow's; at most [MAX_UPCOMING].
     */
    fun upcoming(today: PlanDay?, tomorrow: PlanDay?, mainActivityId: String?): List<UpcomingItem> {
        val todays = today?.items.orEmpty().filter { !it.done && it.activity.id != mainActivityId }.map { UpcomingItem(it, tomorrow = false) }
        val shown = todays.map { it.item.activity.id }.toSet() + listOfNotNull(mainActivityId)
        val next = tomorrow?.items.orEmpty().filter { it.activity.id !in shown }.map { UpcomingItem(it, tomorrow = true) }
        return (todays + next).take(MAX_UPCOMING)
    }
}
