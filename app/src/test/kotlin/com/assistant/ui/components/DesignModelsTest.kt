package com.assistant.ui.components

import com.assistant.domain.learning.ActivityStatus
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.common.FocusArea
import org.junit.Assert.assertEquals
import org.junit.Test

class DesignModelsTest {

    @Test
    fun aDueReviewIsRevisionDueWithItsDaysOverdue() = assertEquals(
        PracticeKind.RevisionDue(3),
        PracticeKind.of(ActivityStatus.DONE, RecommendationReason.ReviewDue("pace", "Pace", 3))
    )

    @Test
    fun aDueStatusWithoutAReviewReasonIsStillRevisionDue() =
        assertEquals(PracticeKind.RevisionDue(null), PracticeKind.of(ActivityStatus.DUE_FOR_REVISION, null))

    @Test
    fun aWeaknessOrPlanItemIsRecommended() {
        assertEquals(PracticeKind.Recommended, PracticeKind.of(ActivityStatus.NEW, RecommendationReason.PlanItem("pace", measured = true)))
        assertEquals(PracticeKind.Recommended, PracticeKind.of(ActivityStatus.DONE, RecommendationReason.WeakSkill("s", "Story", 2.4, 5)))
        assertEquals(PracticeKind.Recommended, PracticeKind.of(null, RecommendationReason.AreaPriority(FocusArea.entries.first(), 40)))
    }

    @Test
    fun varietyPicksAndUnrankedActivitiesAreOptional() {
        assertEquals(PracticeKind.Optional, PracticeKind.of(ActivityStatus.NEW, RecommendationReason.NewActivity))
        assertEquals(PracticeKind.Optional, PracticeKind.of(ActivityStatus.DONE, RecommendationReason.NotPractisedRecently(12)))
        assertEquals(PracticeKind.Optional, PracticeKind.of(ActivityStatus.DONE, null))
    }

    @Test
    fun theTargetScalePlacesValuesAndClampsToTheTrack() {
        val scale = TargetScale(80.0, 220.0)
        assertEquals(0.5f, scale.fraction(150.0), 0.001f)
        assertEquals(0f, scale.fraction(40.0), 0.001f)
        assertEquals(1f, scale.fraction(300.0), 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aScaleWithoutASpanIsRejected() {
        TargetScale(100.0, 100.0)
    }
}
