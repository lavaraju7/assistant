package com.assistant.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.assistant.R
import com.assistant.ui.titleRes
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.RecommendationReason
import com.assistant.feature.goals.labelRes
import com.assistant.feature.plan.planItemTitle
import com.assistant.ui.components.formatBand

/*
 * Wording for recommendation reasons, shared by Home and Recommended drills (M11 Task 6) so both
 * always explain a pick the same way. Weak-skill reasons are labelled as AI ratings.
 */

fun focusName(rec: ActivityRecommendation): String? = when (val reason = rec.reason) {
    is RecommendationReason.ReviewDue -> reason.skillName
    is RecommendationReason.WeakSkill -> reason.skillName
    is RecommendationReason.RecentSlip -> reason.skillName
    is RecommendationReason.WeakInContext -> reason.skillName
    else -> rec.targetSkillId?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }
}

@Composable
fun reasonText(reason: RecommendationReason): String = when (reason) {
    is RecommendationReason.ReviewDue ->
        if (reason.daysOverdue > 0) stringResource(R.string.reason_review_overdue, reason.skillName, reason.daysOverdue)
        else stringResource(R.string.reason_review_due, reason.skillName)
    is RecommendationReason.WeakSkill ->
        stringResource(R.string.reason_weak_skill, reason.skillName, formatBand(reason.level), reason.sessionCount)
    is RecommendationReason.RecentSlip -> stringResource(R.string.reason_recent_slip, reason.skillName)
    is RecommendationReason.WeakInContext ->
        stringResource(R.string.reason_weak_in_context, reason.skillName, formatBand(reason.contextMean), reason.sessions)
    is RecommendationReason.FocusObjective -> stringResource(R.string.reason_focus_objective, stringResource(reason.objective.labelRes()))
    is RecommendationReason.AreaPriority ->
        stringResource(R.string.reason_area_priority, stringResource(reason.area.titleRes), reason.weightPercent)
    is RecommendationReason.NotPractisedRecently ->
        if (reason.days > 0) stringResource(R.string.reason_not_practised, reason.days) else stringResource(R.string.reason_not_practised_today)
    RecommendationReason.NewActivity -> stringResource(R.string.reason_new_activity)
    is RecommendationReason.StartingPoint -> stringResource(R.string.reason_starting_point, stringResource(reason.area.titleRes))
    is RecommendationReason.PlanItem -> stringResource(
        if (reason.measured) R.string.reason_plan_item_measured else R.string.reason_plan_item_ai,
        planItemTitle(reason.itemKey)
    )
}
