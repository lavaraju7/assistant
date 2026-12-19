package com.assistant.attempt

import com.assistant.domain.attempt.AttemptComparison
import com.assistant.domain.attempt.LoadAttemptComparisonUseCase
import com.assistant.domain.attempt.Measure
import com.assistant.domain.attempt.NotComparable
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.InMemorySessionRepository
import com.assistant.testing.NoEvaluations
import com.assistant.testing.speechReport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadAttemptComparisonUseCaseTest {

    private val recordings = FakeRecordingRepository()
    private val sessions = InMemorySessionRepository()
    private val useCase = LoadAttemptComparisonUseCase(recordings, NoEvaluations, sessions)

    private val words = List(40) { AsrWord("word$it", it * 100L, it * 100L + 80) }

    private suspend fun attempt(id: String, exercise: String, at: Long, wpm: Double = 130.0, wordList: List<AsrWord> = words) {
        recordings.saveRecording(
            RecordingItem(id = id, filePath = "", durationMs = 60_000L, createdAt = at),
            wordList, speechReport(fillers = 2.0, wpm = wpm), "asr", PracticeSessions.sessionIdFor(id)
        )
        sessions.saveSession(PracticeSessions.create(id, exercise, at, at + 1))
    }

    @Test
    fun aSecondAttemptIsComparedWithTheFirstAtTheSameExercise() = runTest {
        attempt("r1", "ex-a", 1_000L, wpm = 120.0)
        attempt("r2", "ex-a", 2_000L, wpm = 140.0)
        val result = useCase.load("r2") as AttemptComparison.Comparable
        assertEquals("r1", result.previous.recordingId)
        val pace = result.measured.first { it.measure == Measure.PACE }
        assertEquals(120.0, pace.previous, 0.0)
        assertEquals(140.0, pace.current, 0.0)
    }

    @Test
    fun theComparisonIsWithTheLatestEarlierAttemptNotTheFirst() = runTest {
        attempt("r1", "ex-a", 1_000L)
        attempt("r2", "ex-a", 2_000L)
        attempt("r3", "ex-a", 3_000L)
        assertEquals("r2", (useCase.load("r3") as AttemptComparison.Comparable).previous.recordingId)
    }

    @Test
    fun anotherExercisesAttemptIsNeverTheOneCompared() = runTest {
        attempt("r1", "ex-b", 1_000L)
        attempt("r2", "ex-a", 2_000L)
        assertEquals(NotComparable.NO_PREVIOUS, (useCase.load("r2") as AttemptComparison.Refused).reason)
    }

    @Test
    fun theFirstAttemptHasNothingToCompareWith() = runTest {
        attempt("r1", "ex-a", 1_000L)
        assertEquals(NotComparable.NO_PREVIOUS, (useCase.load("r1") as AttemptComparison.Refused).reason)
    }

    @Test
    fun aRecordingMadeForNoExerciseIsNotAnExercise() = runTest {
        assertEquals(NotComparable.NOT_AN_EXERCISE, (useCase.load("missing") as AttemptComparison.Refused).reason)
    }

    @Test
    fun aShortEarlierAttemptIsRefusedRatherThanCompared() = runTest {
        attempt("r1", "ex-a", 1_000L, wordList = words.take(5))
        attempt("r2", "ex-a", 2_000L)
        assertEquals(NotComparable.TOO_SHORT, (useCase.load("r2") as AttemptComparison.Refused).reason)
    }

    @Test
    fun aDeletedEarlierRecordingIsSkipped() = runTest {
        attempt("r1", "ex-a", 1_000L)
        attempt("r2", "ex-a", 2_000L)
        recordings.saved.removeAll { it.recording.id == "r2" }
        attempt("r3", "ex-a", 3_000L)
        assertEquals("r1", (useCase.load("r3") as AttemptComparison.Comparable).previous.recordingId)
    }
}
