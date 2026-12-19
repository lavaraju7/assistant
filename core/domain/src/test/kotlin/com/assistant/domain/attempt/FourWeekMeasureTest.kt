package com.assistant.domain.attempt

import com.assistant.domain.speech.metrics.MetricConfidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FourWeekMeasureTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day
    private val targets = MeasureTargets(pace = 120.0..160.0, fillersPer100Words = 0.0..3.0)

    private var n = 0
    private fun attempt(
        daysAgo: Int,
        wpm: Double = 140.0,
        fillers: Double = 2.0,
        exercise: String = "explain_60s",
        words: Int = 120,
        duration: Double = 60.0,
        confidence: MetricConfidence = MetricConfidence.HIGH,
        hasFacts: Boolean = true,
        ai: Map<String, Int> = emptyMap()
    ) = Attempt(
        recordingId = "r${n++}", exerciseId = exercise, completedAt = now - daysAgo * day, wordCount = words,
        facts = if (hasFacts) AttemptFacts(duration, wpm, fillers, 5.0, confidence) else null, aiBands = ai
    )

    private fun measured(result: FourWeekResult) = result as FourWeekResult.Measured
    private fun reason(result: FourWeekResult) = (result as FourWeekResult.Insufficient).reason

    @Test
    fun noAttemptsIsNotEnoughEvidence() {
        assertEquals(NotEnoughEvidence.NO_REPEATED_EXERCISE, reason(FourWeekMeasure.of(emptyList(), now, targets)))
    }

    @Test
    fun oneAttemptAtEachExerciseIsNotARepeat() {
        val list = listOf(attempt(20, exercise = "a"), attempt(10, exercise = "b"), attempt(2, exercise = "c"))
        assertEquals(NotEnoughEvidence.NO_REPEATED_EXERCISE, reason(FourWeekMeasure.of(list, now, targets)))
    }

    @Test
    fun twoOrThreeAttemptsAreTooFew() {
        val list = listOf(attempt(25), attempt(15), attempt(3))
        assertEquals(NotEnoughEvidence.TOO_FEW_ATTEMPTS, reason(FourWeekMeasure.of(list, now, targets)))
    }

    @Test
    fun fourAttemptsInOneWeekAreTooCloseTogether() {
        val list = listOf(attempt(7), attempt(6), attempt(5), attempt(4))
        assertEquals(NotEnoughEvidence.TOO_CLOSE_TOGETHER, reason(FourWeekMeasure.of(list, now, targets)))
    }

    @Test
    fun attemptsAtDifferentExercisesAreNeverMixed() {
        val list = listOf(
            attempt(27, exercise = "a"), attempt(20, exercise = "b"), attempt(10, exercise = "a"),
            attempt(8, exercise = "b"), attempt(3, exercise = "a"), attempt(2, exercise = "b")
        )
        assertEquals(NotEnoughEvidence.TOO_FEW_ATTEMPTS, reason(FourWeekMeasure.of(list, now, targets)))
    }

    @Test
    fun attemptsOlderThanFourWeeksDoNotCount() {
        val list = listOf(attempt(60), attempt(50), attempt(40), attempt(35), attempt(3))
        assertEquals(NotEnoughEvidence.NO_REPEATED_EXERCISE, reason(FourWeekMeasure.of(list, now, targets)))
    }

    @Test
    fun unusableAttemptsAreLeftOut() {
        val list = listOf(
            attempt(27), attempt(20, words = 5), attempt(14, duration = 5.0), attempt(10, confidence = MetricConfidence.LOW),
            attempt(6, hasFacts = false), attempt(2)
        )
        // Only the first and last are usable.
        assertEquals(NotEnoughEvidence.TOO_FEW_ATTEMPTS, reason(FourWeekMeasure.of(list, now, targets)))
    }

    @Test
    fun fillersFallingTowardTheTargetIsCalledImproved() {
        val list = listOf(
            attempt(27, fillers = 9.0), attempt(21, fillers = 8.0), attempt(10, fillers = 4.0), attempt(2, fillers = 3.0)
        )
        val result = measured(FourWeekMeasure.of(list, now, targets))
        assertEquals("explain_60s", result.exerciseId)
        assertEquals(4, result.attempts)
        assertEquals(25, result.spanDays)
        val fillers = result.changes.single { it.measure == Measure.FILLERS }
        assertEquals(8.5, fillers.earlier, 1e-9)
        assertEquals(3.5, fillers.later, 1e-9)
        assertEquals(Verdict.TOWARD_TARGET, fillers.verdict)
    }

    @Test
    fun paceDriftingFurtherFromTheRangeIsCalledAway() {
        val list = listOf(attempt(27, wpm = 150.0), attempt(20, wpm = 150.0), attempt(8, wpm = 185.0), attempt(2, wpm = 195.0))
        val pace = measured(FourWeekMeasure.of(list, now, targets)).changes.single { it.measure == Measure.PACE }
        assertEquals(Verdict.AWAY_FROM_TARGET, pace.verdict)
    }

    @Test
    fun aSmallDifferenceIsNoClearChange() {
        val list = listOf(attempt(27, fillers = 6.0), attempt(20, fillers = 6.2), attempt(8, fillers = 6.0), attempt(2, fillers = 5.9))
        val fillers = measured(FourWeekMeasure.of(list, now, targets)).changes.single { it.measure == Measure.FILLERS }
        assertEquals(Verdict.NO_CLEAR_CHANGE, fillers.verdict)
    }

    @Test
    fun valuesInsideTheRangeInBothHalvesAreInRangeNotImproved() {
        val list = listOf(attempt(27, wpm = 130.0), attempt(20, wpm = 135.0), attempt(8, wpm = 150.0), attempt(2, wpm = 155.0))
        val pace = measured(FourWeekMeasure.of(list, now, targets)).changes.single { it.measure == Measure.PACE }
        assertEquals(Verdict.IN_RANGE, pace.verdict)
    }

    @Test
    fun onlyMeasuresWithATargetAreJudged() {
        val list = listOf(attempt(27), attempt(20), attempt(8), attempt(2))
        val measures = measured(FourWeekMeasure.of(list, now, targets)).changes.map { it.measure }
        assertEquals(listOf(Measure.PACE, Measure.FILLERS), measures)
    }

    @Test
    fun theAiRatingNeverEntersTheMeasure() {
        val withRatings = listOf(
            attempt(27, ai = mapOf("clarity" to 1)), attempt(20, ai = mapOf("clarity" to 1)),
            attempt(8, ai = mapOf("clarity" to 5)), attempt(2, ai = mapOf("clarity" to 5))
        )
        val without = withRatings.map { it.copy(aiBands = emptyMap()) }
        assertEquals(FourWeekMeasure.of(without, now, targets), FourWeekMeasure.of(withRatings, now, targets))
    }

    @Test
    fun theExerciseWithMostAttemptsIsTheOneMeasured() {
        val list = listOf(
            attempt(27, exercise = "a"), attempt(24, exercise = "b"), attempt(20, exercise = "a"), attempt(16, exercise = "b"),
            attempt(12, exercise = "a"), attempt(9, exercise = "b"), attempt(5, exercise = "a"), attempt(2, exercise = "b"),
            attempt(1, exercise = "b")
        )
        assertEquals("b", measured(FourWeekMeasure.of(list, now, targets)).exerciseId)
        assertTrue(measured(FourWeekMeasure.of(list, now, targets)).attempts == 5)
    }
}
