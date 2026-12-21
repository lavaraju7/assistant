package com.assistant.feature.recommendations

import com.assistant.domain.learning.ActivityProgress
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.ActivityStatus
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.ui.components.PracticeKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** DESIGN-SPEC.md 6.2: one tag per drill from the domain, and the list sorted by why it is offered. */
class DrillRowsTest {

    private fun row(index: Int, reason: RecommendationReason, status: ActivityStatus = ActivityStatus.NEW, top: Boolean = false): DrillRow {
        val activity = PracticeActivityCatalog.ALL[index]
        val progress = ActivityProgress(status, null)
        return DrillRow(
            ActivityRecommendation(activity, null, reason, score = 1.0, computedAt = 0L),
            emptySet(),
            progress,
            DrillRows.kindOf(status, reason, isTopPick = top)
        )
    }

    @Test
    fun homesPickIsRecommendedEvenWhenChosenForVariety() {
        assertEquals(PracticeKind.Recommended, DrillRows.kindOf(ActivityStatus.NEW, RecommendationReason.NewActivity, isTopPick = true))
        assertEquals(PracticeKind.Optional, DrillRows.kindOf(ActivityStatus.NEW, RecommendationReason.NewActivity, isTopPick = false))
    }

    @Test
    fun aDueReviewStaysRevisionDueWithItsDaysEvenAsTheTopPick() {
        val reason = RecommendationReason.ReviewDue("pace", "Pace", daysOverdue = 3)
        assertEquals(PracticeKind.RevisionDue(3), DrillRows.kindOf(ActivityStatus.DUE_FOR_REVISION, reason, isTopPick = true))
    }

    @Test
    fun theTopPickStaysFirstAndTheRestGoRecommendedThenRevisionThenOptional() {
        val top = row(0, RecommendationReason.NewActivity, top = true)
        val optional = row(1, RecommendationReason.NotPractisedRecently(4))
        val review = row(2, RecommendationReason.ReviewDue("s", "S", 2))
        val weak = row(3, RecommendationReason.PlanItem("pace", measured = true))
        val optional2 = row(4, RecommendationReason.NewActivity)
        val ordered = DrillRows.order(listOf(top, optional, review, weak, optional2), hasTopPick = true)
        assertEquals(listOf(top, weak, review, optional, optional2), ordered)
    }

    @Test
    fun withoutATopPickEveryRowIsSorted() {
        val optional = row(1, RecommendationReason.NewActivity)
        val weak = row(3, RecommendationReason.PlanItem("pace", measured = true))
        assertEquals(listOf(weak, optional), DrillRows.order(listOf(optional, weak), hasTopPick = false))
    }
}
