package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import com.assistant.domain.practice.Difficulty
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.practice.Situation

/** How long an activity takes, as the user thinks of it (PLAN.md U4c). Minutes include reading the feedback. */
enum class DurationBand(val maxMinutes: Int) {
    SHORT(5),
    MEDIUM(10),
    LONG(Int.MAX_VALUE);

    companion object {
        fun of(minutes: Int): DurationBand = entries.first { minutes <= it.maxMinutes }
    }
}

/**
 * The filters on the exercise list (PLAN.md U4c). Each one set narrows the list further; none set
 * shows everything. They combine, and [cleared] turns them all off.
 *
 * @property dueOnly only activities recommended because a review is due.
 * @property recommendedOnly only activities recommended for a reason about this user (a due review,
 *   a weak or slipping skill, a plan item, a chosen focus or a starting point), not merely because
 *   they are new or in a priority area.
 */
data class ActivityFilter(
    val area: FocusArea? = null,
    val situation: Situation? = null,
    val difficulty: Difficulty? = null,
    val duration: DurationBand? = null,
    val recommendedOnly: Boolean = false,
    val dueOnly: Boolean = false
) {
    val isActive: Boolean
        get() = area != null || situation != null || difficulty != null || duration != null || recommendedOnly || dueOnly

    fun cleared(): ActivityFilter = ActivityFilter()

    fun matches(activity: PracticeActivity, area: FocusArea, minutes: Int, reason: RecommendationReason): Boolean =
        (this.area == null || this.area == area) &&
            (situation == null || situation == activity.situation) &&
            (difficulty == null || difficulty == activity.difficulty) &&
            (duration == null || duration == DurationBand.of(minutes)) &&
            (!recommendedOnly || isPersonal(reason)) &&
            (!dueOnly || reason is RecommendationReason.ReviewDue)

    companion object {
        /** True when [reason] is about this user rather than about the activity being new or in a priority area. */
        fun isPersonal(reason: RecommendationReason): Boolean = when (reason) {
            is RecommendationReason.ReviewDue,
            is RecommendationReason.WeakSkill,
            is RecommendationReason.RecentSlip,
            is RecommendationReason.WeakInContext,
            is RecommendationReason.FocusObjective,
            is RecommendationReason.StartingPoint,
            is RecommendationReason.PlanItem -> true
            is RecommendationReason.AreaPriority,
            is RecommendationReason.NotPractisedRecently,
            RecommendationReason.NewActivity -> false
        }
    }
}
