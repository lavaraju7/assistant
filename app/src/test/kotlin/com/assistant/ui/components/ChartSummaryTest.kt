package com.assistant.ui.components

import com.assistant.ui.components.ChartSummary.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChartSummaryTest {
    @Test
    fun anEmptyChartHasNoSummary() = assertNull(ChartSummary.of(emptyList()))

    @Test
    fun aRisingLineSaysUpWithItsEnds() {
        val s = ChartSummary.of(listOf(2f, 3f, 2.5f, 4f))!!
        assertEquals(Direction.UP, s.direction)
        assertEquals(4, s.count)
        assertEquals(2f, s.first, 0f)
        assertEquals(4f, s.last, 0f)
        assertEquals(2f, s.lowest, 0f)
        assertEquals(4f, s.highest, 0f)
    }

    @Test
    fun aFallingLineSaysDown() = assertEquals(Direction.DOWN, ChartSummary.of(listOf(5f, 4f, 3f))!!.direction)

    @Test
    fun aSmallWobbleIsLevel() = assertEquals(Direction.LEVEL, ChartSummary.of(listOf(3f, 4f, 3f, 3.05f))!!.direction)

    @Test
    fun oneOrEqualPointsAreLevel() {
        assertEquals(Direction.LEVEL, ChartSummary.of(listOf(3f))!!.direction)
        assertEquals(Direction.LEVEL, ChartSummary.of(listOf(3f, 3f, 3f))!!.direction)
    }
}
