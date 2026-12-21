package com.assistant.domain.plan

import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.practice.PracticeActivityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The counts at the top of the plan screen, and the per-day done count. */
class PlanSummaryTest {

    private fun item(key: String, status: ItemStatus = ItemStatus.IN_PROGRESS) = WeaknessItem(
        key = key, kind = ItemKind.PACE, dimensionKey = null, baselineValue = 190.0,
        target = TargetRange(120.0, 170.0), current = 160.0, evidenceCount = 3, status = status
    )

    private val plan = WeaknessPlan(
        baselineCompletedAt = 0L,
        open = listOf(item("a"), item("b")),
        waiting = 1,
        mastered = listOf(item("c", ItemStatus.MASTERED))
    )

    @Test
    fun countsWhatIsMetOpenAndWaiting() {
        val summary = PlanSummary.of(plan, since = null)
        assertEquals(4, summary.total)
        assertEquals(1, summary.met)
        assertEquals(2, summary.open)
        assertEquals(1, summary.waiting)
        assertFalse(summary.hasChangeReport)
    }

    @Test
    fun countsWhatImprovedAndSlippedSinceTheLastPractice() {
        val since = SinceLastPractice(
            lastPracticeAt = 1L,
            changes = listOf(
                ItemChange(item("a"), 180.0, ChangeDirection.IMPROVED),
                ItemChange(item("b"), 150.0, ChangeDirection.SLIPPED),
                ItemChange(item("c"), 190.0, ChangeDirection.IMPROVED)
            ),
            skipped = emptyList()
        )
        val summary = PlanSummary.of(plan, since)
        assertEquals(2, summary.improved)
        assertEquals(1, summary.slipped)
        assertTrue(summary.hasChangeReport)
    }

    @Test
    fun aDayCountsOnlyItsDoneItems() {
        val a = PracticeActivityCatalog.ALL[0]
        val b = PracticeActivityCatalog.ALL[1]
        val day = PlanDay(
            LocalDate.of(2026, 12, 21),
            listOf(
                PlannedItem(a, RecommendationReason.NewActivity, done = true),
                PlannedItem(b, RecommendationReason.NewActivity, done = false)
            )
        )
        assertEquals(1, day.doneCount)
        assertFalse(day.isComplete)
        assertEquals(0, PlanDay(LocalDate.of(2026, 12, 22), listOf(PlannedItem(a, RecommendationReason.NewActivity))).doneCount)
    }
}
