package com.assistant.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResumableSessionsTest {

    private fun session(id: String, type: SessionType, startedAt: Long, status: SessionStatus = SessionStatus.ACTIVE) =
        Session(id = id, type = type, mode = "m", startedAt = startedAt, status = status)

    private val unfinished = setOf("int-open", "int-open-old")
    private val awaiting: (Session) -> Boolean = { it.id in unfinished }

    @Test
    fun anUnfinishedInterviewComesBeforeANewerChat() {
        val sessions = listOf(
            session("chat-new", SessionType.CHAT, 500),
            session("int-open", SessionType.INTERVIEW, 100)
        )
        assertEquals("int-open", ResumableSessions.mostRecent(sessions, awaiting)?.id)
    }

    @Test
    fun theNewestUnfinishedInterviewWins() {
        val sessions = listOf(
            session("int-open-old", SessionType.INTERVIEW, 100),
            session("int-open", SessionType.INTERVIEW, 200)
        )
        assertEquals("int-open", ResumableSessions.mostRecent(sessions, awaiting)?.id)
    }

    @Test
    fun withNoUnfinishedInterviewTheLatestChatIsOffered() {
        val sessions = listOf(
            session("int-done", SessionType.INTERVIEW, 900),
            session("chat-old", SessionType.CHAT, 100),
            session("chat-new", SessionType.CHAT, 300)
        )
        assertEquals("chat-new", ResumableSessions.mostRecent(sessions, awaiting)?.id)
    }

    @Test
    fun practiceAndCancelledSessionsAreNeverOffered() {
        val sessions = listOf(
            session("practice-rec", SessionType.PRACTICE, 900, SessionStatus.COMPLETED),
            session("chat-cancelled", SessionType.CHAT, 800, SessionStatus.CANCELLED),
            session("int-open", SessionType.INTERVIEW, 700, SessionStatus.CANCELLED)
        )
        assertNull(ResumableSessions.mostRecent(sessions, awaiting))
    }

    @Test
    fun nothingToResumeForANewUser() {
        assertNull(ResumableSessions.mostRecent(emptyList(), awaiting))
    }

    @Test
    fun olderInterviewsAreNotCheckedOnceANewerOneIsWaiting() {
        val sessions = listOf(
            session("int-open-old", SessionType.INTERVIEW, 100),
            session("int-done", SessionType.INTERVIEW, 150),
            session("int-open", SessionType.INTERVIEW, 200)
        )
        val checked = mutableListOf<String>()

        val offered = ResumableSessions.mostRecent(sessions) { checked += it.id; awaiting(it) }

        assertEquals("int-open", offered?.id)
        assertEquals(listOf("int-open"), checked)
    }
}
