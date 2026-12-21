package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.practice.PracticeActivityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlanDayTest {

    private val a = PracticeActivityCatalog.ALL[0]
    private val b = PracticeActivityCatalog.ALL[1]
    private val day = LocalDate.of(2026, 12, 19)

    private fun item(done: Boolean, activity: com.assistant.domain.practice.PracticeActivity = a) =
        PlannedItem(activity, RecommendationReason.NewActivity, done)

    @Test
    fun aDayIsCompleteOnlyWhenEveryItemIsDone() {
        assertTrue(PlanDay(day, listOf(item(true), item(true, b))).isComplete)
        assertFalse(PlanDay(day, listOf(item(true), item(false, b))).isComplete)
    }

    @Test
    fun anEmptyDayIsNeverComplete() {
        assertFalse(PlanDay(day, emptyList()).isComplete)
    }

    @Test
    fun theLastDoneItemIsTheLatestTickedInPlanOrder() {
        assertEquals(b.id, PlanDay(day, listOf(item(true), item(true, b))).lastDone?.activity?.id)
        assertEquals(a.id, PlanDay(day, listOf(item(true), item(false, b))).lastDone?.activity?.id)
        assertNull(PlanDay(day, listOf(item(false))).lastDone)
    }
}
