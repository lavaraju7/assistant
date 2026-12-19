package com.assistant.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResumableSessionsTest {

    private fun session(id: String, type: SessionType, startedAt: Long, status: SessionStatus = SessionStatus.ACTIVE) =
        Session(id = id, type = type, mode = "m", startedAt = startedAt, status = status)

    @Test
    fun theLatestChatIsOffered() {
        val sessions = listOf(
            session("chat-old", SessionType.CHAT, 100),
            session("chat-new", SessionType.CHAT, 300),
            session("chat-mid", SessionType.CHAT, 200)
        )
        assertEquals("chat-new", ResumableSessions.mostRecent(sessions)?.id)
    }

    @Test
    fun oldInterviewsPracticeAndCancelledSessionsAreNeverOffered() {
        val sessions = listOf(
            session("practice-rec", SessionType.PRACTICE, 900, SessionStatus.COMPLETED),
            session("int-old", SessionType.INTERVIEW, 850),
            session("chat-cancelled", SessionType.CHAT, 800, SessionStatus.CANCELLED),
            session("chat-ok", SessionType.CHAT, 100)
        )
        assertEquals("chat-ok", ResumableSessions.mostRecent(sessions)?.id)
    }

    @Test
    fun nothingToResumeWhenNoChatIsLeft() {
        assertNull(ResumableSessions.mostRecent(listOf(session("int", SessionType.INTERVIEW, 1))))
        assertNull(ResumableSessions.mostRecent(emptyList()))
    }
}
