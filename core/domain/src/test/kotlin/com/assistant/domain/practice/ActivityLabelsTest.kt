package com.assistant.domain.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PLAN.md U4a: every activity says what situation it prepares for and how demanding it is. */
class ActivityLabelsTest {

    @Test
    fun everyActivityHasASituationAndADifficulty() {
        assertTrue(PracticeActivityCatalog.ALL.isNotEmpty())
        PracticeActivityCatalog.ALL.forEach {
            // Non-null by type; the catalog also refuses to load an unlabelled drill.
            assertTrue(it.id, it.situation in Situation.entries && it.difficulty in Difficulty.entries)
        }
    }

    @Test
    fun everyBuiltInDrillIsLabelled() {
        PracticeExercise.BUILT_IN_EXERCISES.forEach { exercise ->
            assertTrue(exercise.id, PracticeActivityCatalog.byId("drill:${exercise.id}") != null)
        }
    }

    @Test
    fun everySituationAndEveryDifficultyHasSomethingToPractise() {
        Situation.entries.forEach { s -> assertTrue("$s", PracticeActivityCatalog.ALL.any { it.situation == s }) }
        Difficulty.entries.forEach { d -> assertTrue("$d", PracticeActivityCatalog.ALL.any { it.difficulty == d }) }
    }

    @Test
    fun storyDrillsAreStorytelling() {
        PracticeExercise.STORY_DRILLS.forEach {
            assertEquals(Situation.STORYTELLING, PracticeActivityCatalog.byId("drill:${it.id}")!!.situation)
        }
    }
}
