package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.PracticeActivityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseEffectTest {

    private val day = ReviewCard.DAY_MS
    private val transitions = PracticeActivityCatalog.byId("drill:practise_transitions")!!
    private val skill = transitions.targetSkills.first()
    private fun obs(id: String, at: Long, score: Double) = SkillObservation(id, skill, "s", score, at, "")

    @Test
    fun aDrillPractisedThreeTimesShowsBeforeAndSinceMeans() {
        val first = 30 * day
        val attempts = (0 until 3).map { ExerciseAttempt("a$it", transitions.exerciseId!!, completedAt = first + it * day) }
        val observations = listOf(
            obs("old", first - 20 * day, 1.0), // outside the 14-day window
            obs("b1", first - 3 * day, 2.0), obs("b2", first - 2 * day, 2.0), obs("b3", first - day, 3.0),
            obs("s1", first, 3.0), obs("s2", first + day, 4.0), obs("s3", first + 2 * day, 4.0)
        )
        val effect = ExerciseEffect.compute(listOf(transitions), attempts, observations).single()
        assertEquals(3, effect.beforeCount)
        assertEquals(7.0 / 3, effect.beforeMean, 1e-9)
        assertEquals(11.0 / 3, effect.sinceMean, 1e-9)
        assertEquals(4.0 / 3, effect.change, 1e-9)
    }

    @Test
    fun tooFewAttemptsOrObservationsShowNothing() {
        val attempts = (0 until 2).map { ExerciseAttempt("a$it", transitions.exerciseId!!, completedAt = 30 * day) }
        assertTrue(ExerciseEffect.compute(listOf(transitions), attempts, emptyList()).isEmpty())
        val enough = (0 until 3).map { ExerciseAttempt("a$it", transitions.exerciseId!!, completedAt = 30 * day) }
        assertTrue(ExerciseEffect.compute(listOf(transitions), enough, listOf(obs("s1", 30 * day, 4.0))).isEmpty())
    }
}
