package com.assistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartAxisTest {
    @Test
    fun theAxisTakesInTheTargetBandWithRoomAroundIt() {
        val axis = ChartAxis.of(listOf(130.0, 150.0), 120.0..170.0)

        assertEquals(115.0, axis.min, 1e-9)
        assertEquals(175.0, axis.max, 1e-9)
    }

    @Test
    fun equalValuesStillGiveASpanAndTheAxisNeverGoesBelowZero() {
        val axis = ChartAxis.of(listOf(0.0, 0.0), null)

        assertEquals(0.0, axis.min, 1e-9)
        assertTrue(axis.max > axis.min)
    }

    @Test
    fun noValuesGiveAUsableAxisAndValuesOutsideItAreClamped() {
        val axis = ChartAxis.of(emptyList(), null)

        assertEquals(0f, axis.fraction(-1.0), 0f)
        assertEquals(1f, axis.fraction(2.0), 0f)
    }
}
