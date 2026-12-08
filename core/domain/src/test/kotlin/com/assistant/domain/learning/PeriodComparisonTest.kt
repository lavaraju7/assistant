package com.assistant.domain.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodComparisonTest {

    @Test
    fun oneValueHasNothingToCompare() {
        assertNull(PeriodComparison.of(listOf(3f), lowerIsBetter = false))
    }

    @Test
    fun halvesAreComparedOldestFirst() {
        val c = PeriodComparison.of(listOf(100f, 100f, 120f, 120f), lowerIsBetter = false)!!
        assertEquals(100f, c.previousPeriodAvg, 0.001f)
        assertEquals(120f, c.thisPeriodAvg, 0.001f)
        assertEquals(20f, c.percentChange, 0.001f)
        assertTrue(c.isImproving)
    }

    @Test
    fun forLowerIsBetterARiseIsNotAnImprovement() {
        assertFalse(PeriodComparison.of(listOf(2f, 4f), lowerIsBetter = true)!!.isImproving)
    }

    @Test
    fun aZeroPreviousMeanGivesNoPercentage() {
        assertEquals(0f, PeriodComparison.of(listOf(0f, 5f), lowerIsBetter = true)!!.percentChange, 0f)
    }

    @Test
    fun periodSizesSplitTheOlderHalfRoundedDownFromTheRest() {
        assertEquals(0 to 0, PeriodComparison.periodSizes(0))
        assertEquals(0 to 1, PeriodComparison.periodSizes(1))
        assertEquals(1 to 1, PeriodComparison.periodSizes(2))
        assertEquals(2 to 3, PeriodComparison.periodSizes(5))
    }

    @Test
    fun countsAndAveragesUseTheSameSplit() {
        // Five values: the previous period is the first two, as periodSizes says.
        val result = PeriodComparison.of(listOf(1f, 3f, 10f, 10f, 10f), lowerIsBetter = false)!!
        assertEquals(2f, result.previousPeriodAvg, 0f)
        assertEquals(10f, result.thisPeriodAvg, 0f)
    }
}
