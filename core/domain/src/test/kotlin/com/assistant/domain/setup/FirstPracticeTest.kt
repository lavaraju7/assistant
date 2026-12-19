package com.assistant.domain.setup

import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.PackExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FirstPracticeTest {

    private fun exercise(id: String, seconds: Int) = PackExercise(id, id, "prompt", seconds, listOf("clarity"))

    @Test
    fun theShortestExerciseIsChosen() {
        assertEquals("b", FirstPractice.shortestExercise(listOf(exercise("a", 90), exercise("b", 45), exercise("c", 120)))?.id)
    }

    @Test
    fun theFirstListedWinsATie() {
        assertEquals("a", FirstPractice.shortestExercise(listOf(exercise("a", 60), exercise("b", 60)))?.id)
    }

    @Test
    fun anExerciseWithNoDurationIsNotAShortOne() {
        assertEquals("b", FirstPractice.shortestExercise(listOf(exercise("a", 0), exercise("b", 60)))?.id)
    }

    @Test
    fun noExercisesGivesNone() {
        assertNull(FirstPractice.shortestExercise(emptyList()))
    }

    @Test
    fun everyBuiltInPackHasAFirstExercise() {
        BuiltInPacks.ALL_BUILT_IN_PACKS.forEach { assertNotNull(it.id, FirstPractice.shortestExercise(it.exercises)) }
    }
}
