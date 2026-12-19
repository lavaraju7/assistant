package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryGoldenSetTest {

    private val stories = StoryGoldenSet.STORIES

    @Test
    fun thereAreTwoStoriesOfEveryShapeWithUniqueIds() {
        assertEquals(12, stories.size)
        assertEquals(stories.size, stories.map { it.id }.toSet().size)
        StoryShape.entries.forEach { shape -> assertEquals(shape.name, 2, stories.count { it.shape == shape }) }
    }

    @Test
    fun everyStoryHasABandForEveryRubricDimensionAndNoOther() {
        stories.forEach { story ->
            assertEquals(story.id, StoryRubric.KEYS.toSet(), story.expectedBands.keys)
            assertTrue(story.id, story.expectedBands.values.all { it in 1..5 })
        }
    }

    @Test
    fun theHandLabelsAgreeWithTheirShapesProbes() {
        // A label that breaks its own probe would make the probe test meaningless.
        stories.forEach { story ->
            story.shape.probes.forEach { (key, direction) ->
                assertTrue("${story.id} $key", direction.accepts(story.expectedBands.getValue(key)))
            }
        }
    }

    @Test
    fun probesNameRealRubricDimensions() {
        StoryShape.entries.forEach { shape -> assertTrue(shape.name, shape.probes.keys.all { it in StoryRubric.KEYS }) }
    }

    @Test
    fun transcriptsAreSpokenLengthAnswersToARealPrompt() {
        stories.forEach { story ->
            val words = story.transcript.split(Regex("\\s+")).size
            // About 45 to 100 seconds at an ordinary pace.
            assertTrue("${story.id} has $words words", words in 90..230)
            assertTrue(story.id, story.prompt.isNotBlank() && story.note.isNotBlank())
        }
    }

    // --- scoring ---

    private fun perfectRun(story: GoldenStory, problems: Int = if (story.shape.isFlawed) 1 else 0) =
        StoryRun(story.id, story.expectedBands.mapValues { it.value }, problems)

    @Test
    fun runsThatMatchTheLabelsPassEveryGate() {
        val runs = stories.flatMap { listOf(perfectRun(it), perfectRun(it)) }
        val result = StoryGoldenScoring.score(runs)
        assertEquals(1.0, result.agreement, 0.0)
        assertEquals(1.0, result.probeHitRate, 0.0)
        assertEquals(1.0, result.consistency!!, 0.0)
        assertEquals(1.0, result.flawedWithProblems, 0.0)
        assertTrue(result.misses.isEmpty())
        assertTrue(result.passes)
    }

    @Test
    fun aModelThatRatesEverythingThreePassesAgreementLooselyButFailsTheProbes() {
        // The trap the probes exist for: middle bands are "within one" of most labels.
        val runs = stories.map { StoryRun(it.id, StoryRubric.KEYS.associateWith { 3 }, problemCount = 1) }
        val result = StoryGoldenScoring.score(runs)
        assertTrue("agreement ${result.agreement}", result.agreement > 0.5)
        assertEquals(0.0, result.probeHitRate, 0.0)
        assertFalse(result.passes)
        assertTrue(result.misses.any { it.startsWith("story-05 story_resolution expected LOW got 3") })
    }

    @Test
    fun bandsThatSwingBetweenRunsLowerConsistency() {
        val story = stories.first()
        val swing = story.expectedBands.mapValues { (_, b) -> if (b >= 3) b - 2 else b + 2 }
        val result = StoryGoldenScoring.score(listOf(perfectRun(story), StoryRun(story.id, swing, 0)))
        assertEquals(0.0, result.consistency!!, 0.0)
        assertFalse(result.passesConsistency)
    }

    @Test
    fun withoutRepeatsConsistencyIsUnknownNotFailed() {
        val result = StoryGoldenScoring.score(stories.map { perfectRun(it) })
        assertNull(result.consistency)
        assertTrue(result.passesConsistency)
    }

    @Test
    fun failedRunsCountAgainstCompletionAndMissingBandsMissTheirProbe() {
        val story = StoryGoldenSet.byId("story-05")!!
        val runs = listOf(
            StoryRun(story.id, emptyMap(), 0, completed = false),
            StoryRun(story.id, story.expectedBands - "story_resolution", 1)
        )
        val result = StoryGoldenScoring.score(runs)
        assertEquals(1, result.completedRuns)
        assertEquals(2, result.totalRuns)
        assertEquals(0.0, result.probeHitRate, 0.0)
        assertEquals(listOf("story-05 story_resolution expected LOW got none"), result.misses)
    }

    @Test
    fun flawedStoriesWithNoProblemNamedAreCounted() {
        val runs = stories.filter { it.shape.isFlawed }.map { perfectRun(it, problems = 0) }
        assertEquals(0.0, StoryGoldenScoring.score(runs).flawedWithProblems, 0.0)
    }
}
