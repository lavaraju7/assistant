package com.assistant.feature.history

import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.testing.AssessedRecordings
import com.assistant.testing.FakeRecordingRepository
import com.assistant.domain.practice.PracticeSessions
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
    private val recordings = FakeRecordingRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun session(id: String, startedAt: Long) = Session(id, SessionType.CHAT, "general_chat", startedAt = startedAt)

    @Test
    fun loadingUntilTheFirstListArrives() = runTest(dispatcher) {
        val vm = HistoryViewModel(sessions, assessed, recordings)
        assertTrue(vm.uiState.value.isLoading)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.entries.isEmpty())
    }

    @Test
    fun followsTheStoredSessions() = runTest(dispatcher) {
        sessions.saveSession(session("a", 1))
        val vm = HistoryViewModel(sessions, assessed, recordings).also { advanceUntilIdle() }
        assertEquals(listOf("a"), vm.uiState.value.entries.map { it.session.id })

        sessions.saveSession(session("b", 2))
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), vm.uiState.value.entries.map { it.session.id })
    }

    @Test
    fun deletingRemovesTheSessionFromTheList() = runTest(dispatcher) {
        sessions.saveSession(session("a", 1))
        sessions.saveSession(session("b", 2))
        val vm = HistoryViewModel(sessions, assessed, recordings).also { advanceUntilIdle() }

        vm.askDelete(vm.uiState.value.entries.first { it.session.id == "a" })
        vm.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf("b"), vm.uiState.value.entries.map { it.session.id })
    }

    @Test
    fun aPracticeRecordingWithoutFeedbackIsKnownAndUpdatesWhenFeedbackArrives() = runTest(dispatcher) {
        // An evaluation that failed stores nothing, so the recording stays without feedback (PLAN.md U2c).
        sessions.saveSession(com.assistant.domain.practice.PracticeSessions.create("rec1", "ex", 1, 2))
        val vm = HistoryViewModel(sessions, assessed, recordings).also { advanceUntilIdle() }
        assertFalse("rec1" in vm.uiState.value.recordingsWithFeedback)

        assessed.ids.value = setOf("rec1")
        advanceUntilIdle()

        assertTrue("rec1" in vm.uiState.value.recordingsWithFeedback)
    }

    @Test
    fun nothingIsDeletedUntilTheQuestionIsAnswered() = runTest(dispatcher) {
        sessions.saveSession(session("a", 1))
        val vm = HistoryViewModel(sessions, assessed, recordings).also { advanceUntilIdle() }

        vm.askDelete(vm.uiState.value.entries.single())
        vm.cancelDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf("a"), vm.uiState.value.entries.map { it.session.id })
        assertTrue(recordings.deletedIds.isEmpty())
    }

    @Test
    fun deletingAPracticeEntryAlsoDeletesItsAudio() = runTest(dispatcher) {
        sessions.saveSession(PracticeSessions.create("rec1", "explain_60s", 1, 2))
        val vm = HistoryViewModel(sessions, assessed, recordings).also { advanceUntilIdle() }

        vm.askDelete(vm.uiState.value.entries.single())
        vm.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf("rec1"), recordings.deletedIds)
        assertTrue(vm.uiState.value.entries.isEmpty())
    }

    @Test
    fun filtersKeepBaselineApartFromPractice() = runTest(dispatcher) {
        sessions.saveSession(session("chat", 1))
        sessions.saveSession(PracticeSessions.create("drill", "explain_60s", 2, 3))
        sessions.saveSession(PracticeSessions.create("base", "baseline_intro", 4, 5))
        val vm = HistoryViewModel(sessions, assessed, recordings).also { advanceUntilIdle() }

        fun shown(filter: HistoryFilter): Set<String> {
            vm.selectFilter(filter)
            return vm.uiState.value.shown.map { it.session.id }.toSet()
        }
        assertEquals(3, shown(HistoryFilter.ALL).size)
        assertEquals(setOf("chat"), shown(HistoryFilter.CONVERSATION))
        assertEquals(setOf("practice-drill"), shown(HistoryFilter.PRACTICE))
        assertEquals(setOf("practice-base"), shown(HistoryFilter.BASELINE))
        assertEquals("Introduce yourself", vm.uiState.value.shown.single().exerciseTitle)
    }
}
