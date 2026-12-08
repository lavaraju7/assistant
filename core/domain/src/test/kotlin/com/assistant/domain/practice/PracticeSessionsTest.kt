package com.assistant.domain.practice

import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PracticeSessionsTest {

    @Test
    fun sessionIdAndRecordingIdRoundTrip() {
        val sessionId = PracticeSessions.sessionIdFor("rec-42")
        assertEquals("rec-42", PracticeSessions.recordingIdFor(sessionId))
    }

    @Test
    fun otherSessionIdsAreNotPracticeSessions() {
        assertNull(PracticeSessions.recordingIdFor("4f1c-chat-session"))
        assertNull(PracticeSessions.recordingIdFor("practice-"))
    }

    @Test
    fun createdSessionIsACompletedPracticeSessionForTheExercise() {
        val session = PracticeSessions.create("rec-42", "explain_60s", startedAt = 1_000, endedAt = 61_000)
        assertEquals(PracticeSessions.sessionIdFor("rec-42"), session.id)
        assertEquals(SessionType.PRACTICE, session.type)
        assertEquals("explain_60s", session.mode)
        assertEquals(SessionStatus.COMPLETED, session.status)
        assertEquals(61_000L, session.endedAt)
    }
}
