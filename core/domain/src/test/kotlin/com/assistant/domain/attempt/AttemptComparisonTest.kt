package com.assistant.domain.attempt

import com.assistant.domain.speech.metrics.MetricConfidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttemptComparisonTest {

    private fun facts(
        duration: Double = 60.0, wpm: Double = 130.0, fillers: Double = 2.0, pauses: Double = 5.0,
        confidence: MetricConfidence = MetricConfidence.HIGH
    ) = AttemptFacts(duration, wpm, fillers, pauses, confidence)

    private fun attempt(
        id: String = "r1", exercise: String = "ex", at: Long = 100L, words: Int = 120,
        facts: AttemptFacts? = facts(), ai: Map<String, Int> = emptyMap()
    ) = Attempt(id, exercise, at, words, facts, ai)

    private fun refusal(previous: Attempt?, current: Attempt) =
        (AttemptComparisons.compare(previous, current) as AttemptComparison.Refused).reason

    private fun comparable(previous: Attempt, current: Attempt) =
        AttemptComparisons.compare(previous, current) as AttemptComparison.Comparable

    @Test
    fun theSameExerciseRepeatedIsComparedMeasuredFirst() {
        val c = comparable(
            attempt("a", at = 1, facts = facts(wpm = 120.0, fillers = 4.0), ai = mapOf("clarity" to 3)),
            attempt("b", at = 2, facts = facts(wpm = 140.0, fillers = 1.0), ai = mapOf("clarity" to 4))
        )
        assertEquals(listOf(Measure.PACE, Measure.FILLERS, Measure.PAUSES, Measure.DURATION), c.measured.map { it.measure })
        assertEquals(Direction.HIGHER, c.measured.first { it.measure == Measure.PACE }.direction)
        assertEquals(Direction.LOWER, c.measured.first { it.measure == Measure.FILLERS }.direction)
        assertEquals(Direction.SAME, c.measured.first { it.measure == Measure.PAUSES }.direction)
        assertEquals(listOf(BandChange("clarity", 3, 4)), c.aiChanges)
    }

    @Test
    fun smallDifferencesAreTheSame() {
        val c = comparable(attempt("a", facts = facts(wpm = 130.0, fillers = 2.0)), attempt("b", facts = facts(wpm = 133.0, fillers = 2.3)))
        assertTrue(c.measured.all { it.direction == Direction.SAME })
    }

    @Test
    fun onlyDimensionsScoredInBothAttemptsAreCompared() {
        val c = comparable(
            attempt("a", ai = mapOf("clarity" to 3, "grammar" to 2)),
            attempt("b", ai = mapOf("clarity" to 3, "vocabulary" to 5))
        )
        assertEquals(listOf("clarity"), c.aiChanges.map { it.dimension })
    }

    @Test
    fun noEarlierAttemptIsRefused() {
        assertEquals(NotComparable.NO_PREVIOUS, refusal(null, attempt()))
    }

    @Test
    fun differentExercisesAreRefused() {
        assertEquals(NotComparable.DIFFERENT_EXERCISE, refusal(attempt("a", exercise = "x"), attempt("b", exercise = "y")))
    }

    @Test
    fun aRecordingNotMadeForAnExerciseIsRefused() {
        assertEquals(NotComparable.NOT_AN_EXERCISE, refusal(attempt("a", exercise = ""), attempt("b", exercise = "")))
    }

    @Test
    fun anAttemptWithNoWordsIsRefused() {
        assertEquals(NotComparable.NO_TRANSCRIPT, refusal(attempt("a", words = 0), attempt("b")))
        assertEquals(NotComparable.NO_TRANSCRIPT, refusal(attempt("a"), attempt("b", words = 0)))
    }

    @Test
    fun aTooShortAttemptIsRefused() {
        assertEquals(NotComparable.TOO_SHORT, refusal(attempt("a", facts = facts(duration = 8.0)), attempt("b")))
        assertEquals(NotComparable.TOO_SHORT, refusal(attempt("a"), attempt("b", words = 12)))
    }

    @Test
    fun anAttemptWhoseMeasuresAreGoneIsRefused() {
        assertEquals(NotComparable.NO_MEASURES, refusal(attempt("a", facts = null), attempt("b")))
    }

    @Test
    fun lowConfidenceOnEitherAttemptIsNotCompared() {
        assertEquals(NotComparable.LOW_CONFIDENCE, refusal(attempt("a", facts = facts(confidence = MetricConfidence.LOW)), attempt("b")))
        assertEquals(NotComparable.LOW_CONFIDENCE, refusal(attempt("a"), attempt("b", facts = facts(confidence = MetricConfidence.LOW))))
        comparable(attempt("a", facts = facts(confidence = MetricConfidence.MEDIUM)), attempt("b"))
    }

    @Test
    fun speakingTimesMoreThanThirtyPercentApartAreNotCompared() {
        assertEquals(NotComparable.DIFFERENT_LENGTH, refusal(attempt("a", facts = facts(duration = 60.0)), attempt("b", facts = facts(duration = 40.0))))
        assertEquals(NotComparable.DIFFERENT_LENGTH, refusal(attempt("a", facts = facts(duration = 40.0)), attempt("b", facts = facts(duration = 60.0))))
        // 30% of the longer one exactly is still alike.
        comparable(attempt("a", facts = facts(duration = 60.0)), attempt("b", facts = facts(duration = 42.0)))
    }

    @Test
    fun theLatestEarlierAttemptAtTheSameExerciseIsTheOneBefore() {
        val current = attempt("c", at = 30)
        val others = listOf(
            attempt("a", at = 10), attempt("b", at = 20), attempt("d", at = 40),
            attempt("e", exercise = "other", at = 25), current
        )
        assertEquals("b", AttemptComparisons.previousOf(current, others)?.recordingId)
    }

    @Test
    fun theFirstAttemptHasNoPreviousOne() {
        val current = attempt("a", at = 10)
        assertNull(AttemptComparisons.previousOf(current, listOf(current, attempt("b", at = 20))))
    }
}
