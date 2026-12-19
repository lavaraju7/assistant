package com.assistant.attempt

import com.assistant.domain.attempt.LoadRecentAttemptsUseCase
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

class LoadRecentAttemptsUseCaseTest {

    private val recordings = FakeRecordingRepository()
    private val sessions = InMemorySessionRepository()
    private val useCase = LoadRecentAttemptsUseCase(recordings, NoEvaluations, sessions)
    private val words = List(40) { AsrWord("word$it", it * 100L, it * 100L + 80) }

    private suspend fun attempt(id: String, exercise: String, at: Long) {
        recordings.saveRecording(
            RecordingItem(id = id, filePath = "", durationMs = 60_000L, createdAt = at),
            words, speechReport(fillers = 2.0, wpm = 130.0), "asr", PracticeSessions.sessionIdFor(id)
        )
        sessions.saveSession(PracticeSessions.create(id, exercise, at, at + 1))
    }

    @Test
    fun everyRecentAttemptWithItsRecordingIsReturnedWithItsMeasures() = runTest {
        attempt("r1", "ex-a", 5_000L)
        attempt("r2", "ex-b", 6_000L)
        val loaded = useCase.load(sinceMs = 0L).sortedBy { it.completedAt }
        assertEquals(listOf("r1", "r2"), loaded.map { it.recordingId })
        assertEquals(listOf("ex-a", "ex-b"), loaded.map { it.exerciseId })
        assertEquals(130.0, loaded.first().facts!!.wordsPerMinute, 0.0)
    }

    @Test
    fun olderAttemptsAndDeletedRecordingsAreLeftOut() = runTest {
        attempt("old", "ex-a", 1_000L)
        attempt("kept", "ex-a", 9_000L)
        attempt("gone", "ex-a", 9_500L)
        recordings.saved.removeAll { it.recording.id == "gone" }
        assertEquals(listOf("kept"), useCase.load(sinceMs = 5_000L).map { it.recordingId })
    }
}
