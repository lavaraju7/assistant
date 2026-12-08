package com.assistant.domain.interview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedTextValidatorTest {

    @Test
    fun trimmedQuestionIsAccepted() {
        val result = GeneratedTextValidator.validate("  How would you shard this table?  ")
        assertEquals(GeneratedTextValidator.Result.Valid("How would you shard this table?"), result)
    }

    @Test
    fun blankTextIsRejected() {
        assertTrue(GeneratedTextValidator.validate("   ") is GeneratedTextValidator.Result.Invalid)
    }

    @Test
    fun runawayTextIsRejected() {
        val long = "word ".repeat(GeneratedTextValidator.MAX_CHARS)
        assertTrue(GeneratedTextValidator.validate(long) is GeneratedTextValidator.Result.Invalid)
    }

    @Test
    fun personalityJudgementIsRejected() {
        val result = GeneratedTextValidator.validate("You seem nervous. Why is that?")
        assertTrue(result is GeneratedTextValidator.Result.Invalid)
    }
}
