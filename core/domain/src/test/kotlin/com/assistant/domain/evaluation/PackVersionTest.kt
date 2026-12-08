package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackVersionTest {

    @Test
    fun numericPartsCompareAsNumbers() {
        assertTrue(PackVersion.compare("1.10.0", "1.9.0") > 0)
        assertTrue(PackVersion.compare("2.0.0", "10.0.0") < 0)
        assertEquals("1.10.0", listOf("1.9.0", "1.10.0", "1.2.3").maxWithOrNull(PackVersion))
    }

    @Test
    fun releaseIsNewerThanItsPreRelease() {
        assertTrue(PackVersion.compare("1.0.0", "1.0.0-beta") > 0)
        assertTrue(PackVersion.compare("1.0.0-alpha", "1.0.0-beta") < 0)
        assertEquals(0, PackVersion.compare("1.0.0+build1", "1.0.0"))
    }
}
