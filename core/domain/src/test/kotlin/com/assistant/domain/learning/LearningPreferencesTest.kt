package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import com.assistant.domain.common.LearningObjective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningPreferencesTest {

    private val defaults = LearningPreferences.DEFAULT

    private fun LearningPreferences.share(area: FocusArea) = forArea(area).weightPercent

    @Test
    fun defaultsAreValidWithEveryAreaOnSplitEvenly() {
        assertTrue(defaults.problems().toString(), defaults.isValid)
        assertEquals(FocusArea.entries, defaults.areas.map { it.area })
        assertTrue(defaults.areas.all { it.enabled && it.weightPercent == 25 })
    }

    @Test
    fun withWeightSharesTheRestAmongTheOthersInProportion() {
        val prefs = defaults.withWeight(FocusArea.CLARITY_STRUCTURE, 55)
        assertEquals(55, prefs.share(FocusArea.CLARITY_STRUCTURE))
        assertEquals(listOf(15, 15, 15), FocusArea.entries.drop(1).map { prefs.share(it) })
        assertTrue(prefs.isValid)

        // Unequal others keep their proportions: 40 / 20 / 20 of the 60 left after STORYTELLING takes 40.
        val uneven = defaults.withWeight(FocusArea.DELIVERY, 40).withWeight(FocusArea.LANGUAGE, 20)
        val before = FocusArea.entries.associateWith { uneven.share(it) }
        val moved = uneven.withWeight(FocusArea.STORYTELLING, 40)
        assertEquals(100, FocusArea.entries.sumOf { moved.share(it) })
        assertTrue(moved.isValid)
        assertEquals(40, moved.share(FocusArea.STORYTELLING))
        assertTrue("a larger share stays larger", before.getValue(FocusArea.DELIVERY) >= before.getValue(FocusArea.LANGUAGE) &&
            moved.share(FocusArea.DELIVERY) >= moved.share(FocusArea.LANGUAGE))
    }

    @Test
    fun withWeightRoundsToStepsAndLeavesEveryOtherAreaItsMinimum() {
        assertEquals(60, defaults.withWeight(FocusArea.STORYTELLING, 62).share(FocusArea.STORYTELLING))
        val maxed = defaults.withWeight(FocusArea.STORYTELLING, 100)
        assertEquals(70, maxed.share(FocusArea.STORYTELLING))
        assertTrue(FocusArea.entries.filter { it != FocusArea.STORYTELLING }.all { maxed.share(it) == 10 })
        assertEquals(10, defaults.withWeight(FocusArea.STORYTELLING, -20).share(FocusArea.STORYTELLING))
        assertTrue(maxed.isValid)
    }

    @Test
    fun withWeightIsIgnoredForADisabledAreaOrWhenOnlyOneIsOn() {
        val noDelivery = defaults.withAreaEnabled(FocusArea.DELIVERY, false)
        assertSame(noDelivery, noDelivery.withWeight(FocusArea.DELIVERY, 50))
        val onlyOne = FocusArea.entries.drop(1).fold(defaults) { p, a -> p.withAreaEnabled(a, false) }
        assertEquals(100, onlyOne.share(FocusArea.CLARITY_STRUCTURE))
        assertSame(onlyOne, onlyOne.withWeight(FocusArea.CLARITY_STRUCTURE, 30))
    }

    @Test
    fun disablingAnAreaGivesItsShareToTheOthersAndKeepsTheSplitValid() {
        val prefs = defaults.withWeight(FocusArea.CLARITY_STRUCTURE, 40).withAreaEnabled(FocusArea.CLARITY_STRUCTURE, false)
        assertFalse(prefs.forArea(FocusArea.CLARITY_STRUCTURE).enabled)
        assertEquals(0, prefs.share(FocusArea.CLARITY_STRUCTURE))
        assertEquals(100, FocusArea.entries.sumOf { prefs.share(it) })
        assertTrue(prefs.problems().toString(), prefs.isValid)
        assertTrue(FocusArea.entries.drop(1).all { prefs.share(it) >= LearningPreferences.MIN_ENABLED_WEIGHT })
    }

    @Test
    fun theLastEnabledAreaCannotBeTurnedOff() {
        val onlyOne = FocusArea.entries.drop(1).fold(defaults) { p, a -> p.withAreaEnabled(a, false) }
        assertSame(onlyOne, onlyOne.withAreaEnabled(FocusArea.CLARITY_STRUCTURE, false))
    }

    @Test
    fun turningAnAreaBackOnGivesItAnEqualShareAndKeepsItsObjectives() {
        val off = defaults.withObjective(LearningObjective.TELL_STORIES, true).withAreaEnabled(FocusArea.STORYTELLING, false)
        val on = off.withAreaEnabled(FocusArea.STORYTELLING, true)
        assertTrue(on.isValid)
        assertEquals(25, on.share(FocusArea.STORYTELLING))
        assertEquals(setOf(LearningObjective.TELL_STORIES), on.forArea(FocusArea.STORYTELLING).objectives)
    }

    @Test
    fun anySequenceOfTogglesAndShareChangesStaysValid() {
        var prefs = defaults
        val steps = 400
        var seed = 7L
        repeat(steps) {
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val area = FocusArea.entries[((seed ushr 33) % FocusArea.entries.size).toInt()]
            prefs = if ((seed ushr 20) % 3L == 0L) {
                prefs.withAreaEnabled(area, !prefs.forArea(area).enabled)
            } else {
                prefs.withWeight(area, ((seed ushr 40) % 101).toInt())
            }
            assertTrue("after step $it: ${prefs.problems()}", prefs.isValid)
        }
    }

    @Test
    fun anObjectiveIsKeptInItsOwnArea() {
        val prefs = defaults.withObjective(LearningObjective.SPEAK_CLEARLY, true)
        assertEquals(setOf(LearningObjective.SPEAK_CLEARLY), prefs.forArea(FocusArea.DELIVERY).objectives)
        assertTrue(prefs.forArea(FocusArea.LANGUAGE).objectives.isEmpty())
        assertTrue(prefs.withObjective(LearningObjective.SPEAK_CLEARLY, false).forArea(FocusArea.DELIVERY).objectives.isEmpty())
    }

    @Test
    fun everyAreaHasAtLeastOneObjective() {
        for (area in FocusArea.entries) {
            assertTrue("$area has no objective", LearningObjective.entries.any { it.area == area })
        }
    }

    @Test
    fun everyCommunicationDimensionBelongsToExactlyOneArea() {
        val dimensions = listOf(
            "articulation", "logical_structure", "clarity", "conciseness", "storytelling",
            "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality"
        ) + com.assistant.domain.evaluation.StoryRubric.KEYS
        for (dimension in dimensions) {
            assertEquals(dimension, 1, FocusArea.entries.count { dimension in it.dimensions })
        }
        assertEquals(dimensions.size, FocusArea.entries.sumOf { it.dimensions.size })
    }

    @Test
    fun problemsAreReported() {
        val broken = LearningPreferences(
            defaults.areas.map { it.copy(weightPercent = 20) }.let { areas ->
                listOf(
                    areas[0].copy(objectives = setOf(LearningObjective.TELL_STORIES)),
                    areas[1].copy(preferredMinutes = 7),
                    areas[2].copy(enabled = false),
                    areas[3]
                )
            }
        )
        val problems = broken.problems()
        assertTrue(problems.any { it is PreferenceProblem.ObjectiveInWrongArea })
        assertTrue(problems.any { it is PreferenceProblem.MinutesNotAllowed })
        assertTrue(problems.any { it is PreferenceProblem.DisabledAreaHasWeight })
        assertTrue(problems.any { it is PreferenceProblem.WeightsDoNotAddUp })
        assertTrue(LearningPreferences(defaults.areas.reversed()).problems().contains(PreferenceProblem.AreaSetMismatch))
    }

    @Test
    fun distributeAddsUpExactlyAndKeepsTheMinimum() {
        for (total in 6..16) {
            val shares = LearningPreferences.distribute(total, listOf(3, 1, 8))
            assertEquals(total, shares.sum())
            assertTrue(shares.all { it >= 2 })
        }
        assertEquals(listOf(5, 5, 5), LearningPreferences.distribute(15, listOf(0, 0, 0)))
    }
}
