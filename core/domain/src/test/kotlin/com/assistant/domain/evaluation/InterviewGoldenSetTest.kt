package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InterviewGoldenSetTest {

    @Test
    fun testTwentyItemsSplitTenAndTen() {
        assertEquals(20, InterviewGoldenSet.ANSWERS.size)
        assertEquals(10, InterviewGoldenSet.ANSWERS.count { it.category == "wrong_but_fluent" })
        assertEquals(10, InterviewGoldenSet.ANSWERS.count { it.category == "correct_but_clumsy" })
    }

    @Test
    fun testIdsAreUnique() {
        val ids = InterviewGoldenSet.ANSWERS.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun testWrongButFluentExpectsLowContentHighCommunication() {
        InterviewGoldenSet.ANSWERS.filter { it.category == "wrong_but_fluent" }.forEach {
            assertTrue("${it.id} content band should be low, was ${it.expectedContentBand}", it.expectedContentBand <= 2)
            assertTrue("${it.id} communication band should be adequate+, was ${it.expectedCommunicationBand}", it.expectedCommunicationBand >= 4)
        }
    }

    @Test
    fun testCorrectButClumsyExpectsHighContentLowCommunication() {
        InterviewGoldenSet.ANSWERS.filter { it.category == "correct_but_clumsy" }.forEach {
            assertTrue("${it.id} content band should be high, was ${it.expectedContentBand}", it.expectedContentBand >= 4)
            assertTrue("${it.id} communication band should be low, was ${it.expectedCommunicationBand}", it.expectedCommunicationBand <= 2)
        }
    }

    @Test
    fun testNoBlankFields() {
        InterviewGoldenSet.ANSWERS.forEach {
            assertTrue("${it.id} question blank", it.question.isNotBlank())
            assertTrue("${it.id} transcript blank", it.transcript.isNotBlank())
            assertTrue("${it.id} description blank", it.description.isNotBlank())
        }
    }
}
