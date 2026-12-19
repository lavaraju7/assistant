package com.assistant.domain.baseline

import com.assistant.domain.learning.ExerciseAttempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineProgressTest {

    private val day = 24L * 60 * 60 * 1000
    private val ids = BaselineTasks.ALL.map { it.id }

    private fun attempt(taskId: String, at: Long, id: String = "a-$taskId-$at") = ExerciseAttempt(id, taskId, "practice-$id", at)

    private fun fullRound(startDay: Int) = ids.mapIndexed { i, id -> attempt(id, (startDay + i) * day) }

    @Test
    fun theBaselineHasFiveDifferentTasksWithUniqueBaselineIds() {
        assertEquals(5, BaselineTasks.ALL.size)
        assertEquals(5, BaselineTasks.ALL.map { it.id }.toSet().size)
        assertTrue(BaselineTasks.ALL.all { BaselineTasks.isBaselineId(it.id) })
        assertTrue("about 15 minutes in all", BaselineTasks.ALL.sumOf { it.targetDurationSec } in 300..600)
        assertEquals(BaselineTasks.ALL.map { it.id }, BaselineTasks.EXERCISES.map { it.id })
    }

    @Test
    fun theBaselineTasksAreNeverInTheDrillCatalog() {
        val catalogIds = com.assistant.domain.practice.PracticeActivityCatalog.ALL.mapNotNull { it.exerciseId }.toSet()
        assertTrue(ids.none { it in catalogIds })
        assertTrue(com.assistant.domain.practice.PracticeExercise.BUILT_IN_EXERCISES.none { BaselineTasks.isBaselineId(it.id) })
    }

    @Test
    fun nothingDoneMeansAllFiveRemain() {
        val progress = BaselineProgress.from(emptyList())
        assertFalse(progress.hasCompletedRound)
        assertFalse(progress.isInProgress)
        assertEquals(ids, progress.remainingTasks.map { it.id })
        assertEquals(ids.first(), progress.nextTask?.id)
        assertNull(progress.latestRound)
    }

    @Test
    fun ordinaryDrillAttemptsAreIgnored() {
        val progress = BaselineProgress.from(listOf(ExerciseAttempt("x", "explain_60s", null, day)))
        assertFalse(progress.isInProgress)
    }

    @Test
    fun doneTasksLeaveTheRestRemaining() {
        val progress = BaselineProgress.from(listOf(attempt(ids[0], day), attempt(ids[2], 2 * day)))
        assertTrue(progress.isInProgress)
        assertEquals(2, progress.doneCount)
        assertEquals(listOf(ids[1], ids[3], ids[4]), progress.remainingTasks.map { it.id })
        assertEquals(ids[1], progress.nextTask?.id)
        assertFalse(progress.hasCompletedRound)
    }

    @Test
    fun doingATaskAgainBeforeTheRoundEndsReplacesItAndDoesNotCompleteTheRound() {
        val progress = BaselineProgress.from(listOf(attempt(ids[0], day, "first"), attempt(ids[0], 2 * day, "second")))
        assertEquals(1, progress.doneCount)
        assertEquals("second", progress.current.getValue(ids[0]).id)
        assertFalse(progress.hasCompletedRound)
    }

    @Test
    fun fiveTasksMakeARoundCompletedWhenTheLastIsDone() {
        val progress = BaselineProgress.from(fullRound(1).shuffled(java.util.Random(3)))
        assertTrue(progress.hasCompletedRound)
        assertFalse(progress.isInProgress)
        val round = progress.latestRound!!
        assertEquals(5 * day, round.completedAt)
        assertEquals(ids, round.attempts.map { it.exerciseId })
    }

    @Test
    fun aSecondRoundStartsAfterTheFirstAndKeepsBoth() {
        val attempts = fullRound(1) + listOf(attempt(ids[0], 40 * day), attempt(ids[1], 41 * day))
        val progress = BaselineProgress.from(attempts)
        assertEquals(1, progress.rounds.size)
        assertEquals(2, progress.doneCount)
        val repeated = BaselineProgress.from(attempts + fullRound(42).drop(2))
        assertEquals(2, repeated.rounds.size)
        assertFalse(repeated.isInProgress)
    }

    @Test
    fun aRepeatIsDueFourWeeksAfterTheLatestRound() {
        val progress = BaselineProgress.from(fullRound(1)) // completed on day 5
        assertFalse(progress.isRepeatDue(5 * day + 27 * day))
        assertTrue(progress.isRepeatDue(5 * day + 28 * day))
        assertFalse("never due before a first round", BaselineProgress.from(emptyList()).isRepeatDue(1000 * day))
    }

    @Test
    fun noRepeatIsDueWhileOneIsUnderWay() {
        val progress = BaselineProgress.from(fullRound(1) + attempt(ids[0], 40 * day))
        assertFalse(progress.isRepeatDue(100 * day))
    }

    @Test
    fun minutesLeftCountsOnlyTheTasksStillToRecordAndRoundsUp() {
        // 60 + 4 x 90 seconds of speaking, plus 90 seconds per task to read and wait: 870 s.
        assertEquals(15, BaselineProgress.from(emptyList()).minutesLeft)
        // After the 60 s introduction: 4 x (90 + 90) = 720 s.
        assertEquals(12, BaselineProgress.from(listOf(attempt("baseline_intro", day))).minutesLeft)
        val fourDone = ids.take(4).mapIndexed { i, id -> attempt(id, (i + 1) * day) }
        assertEquals(3, BaselineProgress.from(fourDone).minutesLeft)
    }

    @Test
    fun aRoundCanBeSpreadOverSeveralDays() {
        val progress = BaselineProgress.from(listOf(attempt(ids[0], day), attempt(ids[1], 9 * day)))
        assertTrue(progress.isInProgress)
        assertEquals(2, progress.doneCount)
        assertEquals(ids.drop(2), progress.remainingTasks.map { it.id })
    }
}
