package com.assistant.domain.learning

import com.assistant.domain.common.LearningObjective
import com.assistant.domain.common.LearningTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningPreferencesTest {

    private val defaults = LearningPreferences.DEFAULT

    @Test
    fun defaultsAreValidBothTracksOnSplitEvenly() {
        assertTrue(defaults.problems().toString(), defaults.isValid)
        assertTrue(defaults.communication.enabled && defaults.interview.enabled)
        assertEquals(50, defaults.communication.weightPercent)
        assertEquals(50, defaults.interview.weightPercent)
    }

    @Test
    fun withWeightGivesTheOtherTrackTheRest() {
        val prefs = defaults.withWeight(LearningTrack.COMMUNICATION, 60)
        assertEquals(60, prefs.communication.weightPercent)
        assertEquals(40, prefs.interview.weightPercent)
        assertTrue(prefs.isValid)
    }

    @Test
    fun withWeightRoundsToStepsAndKeepsBothEnabledTracksAboveZero() {
        assertEquals(70, defaults.withWeight(LearningTrack.INTERVIEW, 67).interview.weightPercent)
        val maxed = defaults.withWeight(LearningTrack.INTERVIEW, 100)
        assertEquals(90, maxed.interview.weightPercent)
        assertEquals(10, maxed.communication.weightPercent)
        assertEquals(10, defaults.withWeight(LearningTrack.INTERVIEW, -20).interview.weightPercent)
    }

    @Test
    fun withWeightIsIgnoredWhenOnlyOneTrackIsOn() {
        val oneTrack = defaults.withTrackEnabled(LearningTrack.INTERVIEW, false)
        assertSame(oneTrack, oneTrack.withWeight(LearningTrack.COMMUNICATION, 30))
    }

    @Test
    fun disablingATrackGivesTheOtherAllTheWeight() {
        val prefs = defaults.withWeight(LearningTrack.COMMUNICATION, 70)
            .withTrackEnabled(LearningTrack.COMMUNICATION, false)
        assertFalse(prefs.communication.enabled)
        assertEquals(0, prefs.communication.weightPercent)
        assertEquals(100, prefs.interview.weightPercent)
        assertTrue(prefs.isValid)
    }

    @Test
    fun theLastEnabledTrackCannotBeTurnedOff() {
        val oneTrack = defaults.withTrackEnabled(LearningTrack.INTERVIEW, false)
        assertSame(oneTrack, oneTrack.withTrackEnabled(LearningTrack.COMMUNICATION, false))
    }

    @Test
    fun reEnablingATrackSplitsEvenlyAndKeepsItsObjectives() {
        val prefs = defaults
            .withObjective(LearningObjective.BEHAVIOURAL_STORIES, true)
            .withTrackEnabled(LearningTrack.INTERVIEW, false)
            .withTrackEnabled(LearningTrack.INTERVIEW, true)
        assertEquals(50, prefs.interview.weightPercent)
        assertEquals(50, prefs.communication.weightPercent)
        assertEquals(setOf(LearningObjective.BEHAVIOURAL_STORIES), prefs.interview.objectives)
        assertTrue(prefs.isValid)
    }

    @Test
    fun objectivesAreFiledUnderTheirOwnTrack() {
        val prefs = defaults
            .withObjective(LearningObjective.STRUCTURE_ANSWERS, true)
            .withObjective(LearningObjective.TECHNICAL_INTERVIEWS, true)
            .withObjective(LearningObjective.TECHNICAL_INTERVIEWS, false)
        assertEquals(setOf(LearningObjective.STRUCTURE_ANSWERS), prefs.communication.objectives)
        assertTrue(prefs.interview.objectives.isEmpty())
    }

    @Test
    fun noTrackEnabledIsAProblem() {
        val prefs = LearningPreferences(
            communication = TrackPreference(LearningTrack.COMMUNICATION, enabled = false, weightPercent = 0),
            interview = TrackPreference(LearningTrack.INTERVIEW, enabled = false, weightPercent = 0)
        )
        assertTrue(PreferenceProblem.NoTrackEnabled in prefs.problems())
    }

    @Test
    fun weightsThatDoNotAddUpTo100AreAProblem() {
        val prefs = defaults.copy(communication = defaults.communication.copy(weightPercent = 60))
        assertTrue(PreferenceProblem.WeightsDoNotAddUp(110) in prefs.problems())
    }

    @Test
    fun aDisabledTrackWithWeightIsAProblem() {
        val prefs = defaults.copy(interview = defaults.interview.copy(enabled = false))
        assertTrue(PreferenceProblem.DisabledTrackHasWeight(LearningTrack.INTERVIEW) in prefs.problems())
    }

    @Test
    fun weightsOffTheStepAreAProblem() {
        val prefs = defaults.copy(
            communication = defaults.communication.copy(weightPercent = 55),
            interview = defaults.interview.copy(weightPercent = 45)
        )
        assertTrue(PreferenceProblem.WeightNotInSteps(LearningTrack.COMMUNICATION, 55) in prefs.problems())
    }

    @Test
    fun anObjectiveFromTheOtherTrackIsAProblem() {
        val prefs = defaults.copy(
            communication = defaults.communication.copy(objectives = setOf(LearningObjective.REAL_WORLD_SCENARIOS))
        )
        assertTrue(
            PreferenceProblem.ObjectiveInWrongTrack(LearningObjective.REAL_WORLD_SCENARIOS, LearningTrack.COMMUNICATION)
                in prefs.problems()
        )
    }

    @Test
    fun minutesOutsideTheAllowedListAreAProblem() {
        val prefs = defaults.withPreferredMinutes(LearningTrack.INTERVIEW, 7)
        assertTrue(PreferenceProblem.MinutesNotAllowed(LearningTrack.INTERVIEW, 7) in prefs.problems())
        assertTrue(defaults.withPreferredMinutes(LearningTrack.INTERVIEW, 15).isValid)
    }

    @Test
    fun swappedTracksAreAProblem() {
        val prefs = LearningPreferences(communication = defaults.interview, interview = defaults.communication)
        assertTrue(PreferenceProblem.TrackMismatch in prefs.problems())
    }
}
