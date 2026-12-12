package com.assistant.domain.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DevicePowerStateTest {
    private fun power(constrained: Boolean) = object : DevicePowerState {
        override val isConstrained = constrained
    }

    @Test
    fun `unconstrained device keeps the preferred threads`() {
        assertEquals(4, cpuThreadsFor(4, power(false)))
        assertEquals(4, cpuThreadsFor(4, DevicePowerState.Unconstrained))
    }

    @Test
    fun `constrained device halves threads`() {
        assertEquals(2, cpuThreadsFor(4, power(true)))
        assertEquals(3, cpuThreadsFor(6, power(true)))
    }

    @Test
    fun `threads never drop below one`() {
        assertEquals(1, cpuThreadsFor(1, power(true)))
        assertEquals(1, cpuThreadsFor(2, power(true)))
    }

    @Test
    fun `zero preferred threads is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { cpuThreadsFor(0, power(false)) }
    }
}
