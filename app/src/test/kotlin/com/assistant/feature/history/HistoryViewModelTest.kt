package com.assistant.feature.history

import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.testing.AssessedRecordings
import com.assistant.testing.InMemorySessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** PRAGMA_FINDINGS G3: History follows the stored sessions and deletes them. */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val sessions = InMemorySessionRepository()
    private val assessed = AssessedRecordings()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun session(id: String, startedAt: Long) = Session(id, SessionType.CHAT, "general_chat", startedAt = startedAt)

    @Test
    fun loadingUntilTheFirstListArrives() = runTest(dispatcher) {
        val vm = HistoryViewModel(sessions, assessed)
        assertTrue(vm.uiState.value.isLoading)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.sessions.isEmpty())
    }

    @Test
    fun followsTheStoredSessions() = runTest(dispatcher) {
        sessions.saveSession(session("a", 1))
        val vm = HistoryViewModel(sessions, assessed).also { advanceUntilIdle() }
        assertEquals(listOf("a"), vm.uiState.value.sessions.map { it.id })

        sessions.saveSession(session("b", 2))
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), vm.uiState.value.sessions.map { it.id })
    }

    @Test
    fun deletingRemovesTheSessionFromTheList() = runTest(dispatcher) {
        sessions.saveSession(session("a", 1))
        sessions.saveSession(session("b", 2))
        val vm = HistoryViewModel(sessions, assessed).also { advanceUntilIdle() }

        vm.deleteSession("a")
        advanceUntilIdle()

        assertEquals(listOf("b"), vm.uiState.value.sessions.map { it.id })
    }

    @Test
    fun aPracticeRecordingWithoutFeedbackIsKnownAndUpdatesWhenFeedbackArrives() = runTest(dispatcher) {
        // An evaluation that failed stores nothing, so the recording stays without feedback (PLAN.md U2c).
        sessions.saveSession(com.assistant.domain.practice.PracticeSessions.create("rec1", "ex", 1, 2))
        val vm = HistoryViewModel(sessions, assessed).also { advanceUntilIdle() }
        assertFalse("rec1" in vm.uiState.value.recordingsWithFeedback)

        assessed.ids.value = setOf("rec1")
        advanceUntilIdle()

        assertTrue("rec1" in vm.uiState.value.recordingsWithFeedback)
    }
}
