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
}
