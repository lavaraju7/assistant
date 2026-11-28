package com.assistant.domain.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainResultTest {

    @Test
    fun `success holds data`() {
        val result = DomainResult.Success("test")
        assertEquals("test", result.data)
    }

    @Test
    fun `failure holds error message`() {
        val result = DomainResult.Failure("error")
        assertTrue(result.message == "error")
    }
}
