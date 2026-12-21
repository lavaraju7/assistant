package com.assistant.feature.conversation

import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionOrchestrator
import com.assistant.domain.session.SessionType
import com.assistant.domain.session.TurnRole
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.FakeProfileRepository
import com.assistant.testing.InMemorySessionRepository
import com.assistant.testing.ScriptedLlmEngine
import com.assistant.testing.installedModel
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** PRAGMA_FINDINGS G3: the chat screen's stream, stop and retry states, through the real orchestrator. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val sessions = InMemorySessionRepository()
    private val engine = ScriptedLlmEngine()
    private val models = FakeModelRepository(listOf(installedModel(ModelRole.CHAT)))
    private val profiles = FakeProfileRepository()
    private val orchestrator = SessionOrchestrator(sessions, profiles, residencyManager = null, llmEngine = engine)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(sessionId: String? = null) = ConversationViewModel(
        SavedStateHandle(if (sessionId != null) mapOf("sessionId" to sessionId) else emptyMap()),
        orchestrator, sessions, models, profiles
    )

    private fun ConversationViewModel.roles() = uiState.value.turns.map { it.role }

    @Test
    fun opensANewSessionWhenNoneIsNamedOrTheNamedOneIsGone() = runTest(dispatcher) {
        val fresh = viewModel().also { advanceUntilIdle() }
        val missing = viewModel("deleted-id").also { advanceUntilIdle() }

        assertNotNull(fresh.uiState.value.session)
        assertNotEquals("deleted-id", missing.uiState.value.session!!.id)
        assertEquals(2, sessions.sessions.value.size)
    }

    @Test
    fun reopensANamedSessionWithItsTurns() = runTest(dispatcher) {
        sessions.saveSession(Session("s1", SessionType.CHAT, "general_chat"))
        sessions.saveTurn(com.assistant.domain.session.Turn("t1", "s1", 0, TurnRole.USER, "Earlier question"))

        val vm = viewModel("s1").also { advanceUntilIdle() }

        assertEquals("s1", vm.uiState.value.session!!.id)
        assertEquals(listOf("Earlier question"), vm.uiState.value.turns.map { it.text })
        assertEquals(1, sessions.sessions.value.size)
    }

    @Test
    fun theSummaryCountsWhatWasSaidAndClosesAgain() = runTest(dispatcher) {
        sessions.saveSession(Session("s1", SessionType.CHAT, "general_chat"))
        sessions.saveTurn(com.assistant.domain.session.Turn("t1", "s1", 0, TurnRole.USER, "Earlier question"))
        val vm = viewModel("s1").also { advanceUntilIdle() }

        vm.showSummary()
        advanceUntilIdle()
        val summary = vm.uiState.value.summary!!
        assertEquals(1, summary.messages)
        assertEquals(2, summary.words)
        assertEquals(0, summary.ratedMessages)

        vm.hideSummary()
        assertNull(vm.uiState.value.summary)
    }

    @Test
    fun reportsWhetherAChatModelIsInstalled() = runTest(dispatcher) {
        models.models.value = emptyList()
        val vm = viewModel().also { advanceUntilIdle() }
        assertFalse(vm.uiState.value.hasChatModel)

        models.models.value = listOf(installedModel(ModelRole.CHAT_FALLBACK, id = "small"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hasChatModel)
        assertEquals("Model small", vm.uiState.value.activeModelName)

        models.models.value = listOf(installedModel(ModelRole.CHAT, status = ModelStatus.DOWNLOADING))
        advanceUntilIdle()
        assertFalse("a model still downloading cannot chat", vm.uiState.value.hasChatModel)
    }

    @Test
    fun theNamedModelIsTheOneChatsRunOnWhenBothAreInstalled() = runTest(dispatcher) {
        // The resolver prefers the main chat model; the screen must name that one, whatever the list order.
        models.models.value = listOf(installedModel(ModelRole.CHAT_FALLBACK, id = "small"), installedModel(ModelRole.CHAT, id = "main"))
        val vm = viewModel().also { advanceUntilIdle() }
        assertEquals("Model main", vm.uiState.value.activeModelName)
    }

    @Test
    fun aSentMessageStreamsThenSavesBothTurns()= runTest(dispatcher) {
        val hold = CompletableDeferred<Unit>()
        engine.hold = hold
        val vm = viewModel().also { advanceUntilIdle() }

        vm.sendMessage("  What is caching?  ")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isGenerating)
        assertEquals("Hello there", vm.uiState.value.currentStreamingText)

        hold.complete(Unit)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isGenerating)
        assertEquals("", state.currentStreamingText)
        assertEquals(listOf(TurnRole.USER, TurnRole.ASSISTANT), vm.roles())
        assertEquals("What is caching?", state.turns[0].text)
        assertEquals("Hello there friend", state.turns[1].text)
        assertNotNull(state.debugPrompt)
    }

    @Test
    fun blankMessagesAndMessagesWhileGeneratingAreIgnored() = runTest(dispatcher) {
        engine.hold = CompletableDeferred()
        val vm = viewModel().also { advanceUntilIdle() }

        vm.sendMessage("   ")
        advanceUntilIdle()
        assertTrue(sessions.turns.value.isEmpty())

        vm.sendMessage("First")
        advanceUntilIdle()
        vm.sendMessage("Second")
        advanceUntilIdle()
        assertEquals(listOf("First"), sessions.turns.value.map { it.text })
        assertEquals(1, engine.requests.size)
    }

    @Test
    fun stoppingKeepsWhatWasGeneratedAndMarksTheReplyStopped() = runTest(dispatcher) {
        engine.hold = CompletableDeferred()
        val vm = viewModel().also { advanceUntilIdle() }
        vm.sendMessage("Tell me a story")
        advanceUntilIdle()

        vm.stopGeneration()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isGenerating)
        assertTrue(state.isStopped)
        assertEquals(listOf(TurnRole.USER, TurnRole.ASSISTANT), vm.roles())
        assertEquals("Hello there", state.turns[1].text)
    }

    @Test
    fun anEngineFailureShowsTheErrorAndKeepsThePartialReply() = runTest(dispatcher) {
        engine.failAfterWords = 2
        val vm = viewModel().also { advanceUntilIdle() }

        vm.sendMessage("Hi")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isGenerating)
        assertEquals("engine crashed", state.error)
        assertEquals("Hello there", state.turns.last().text)
    }

    @Test
    fun retryReplacesTheLastReplyAndClearsTheError() = runTest(dispatcher) {
        engine.failAfterWords = 1
        val vm = viewModel().also { advanceUntilIdle() }
        vm.sendMessage("Hi")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.error)

        engine.failAfterWords = null
        engine.reply = "Second try"
        vm.retryLastTurn()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.error)
        assertEquals(listOf("Hi", "Second try"), state.turns.map { it.text })
    }

    @Test
    fun retryWithNothingToRetryShowsAnError() = runTest(dispatcher) {
        val vm = viewModel().also { advanceUntilIdle() }
        vm.retryLastTurn()
        advanceUntilIdle()
        assertEquals("No turns to retry", vm.uiState.value.error)
        assertFalse(vm.uiState.value.isGenerating)
    }

    @Test
    fun theSavedTemperatureIsUsedForGeneration() = runTest(dispatcher) {
        profiles.profile.value = UserProfile(
            name = "A", goals = "",
            preferencesJson = ProfilePreferences.withGenerationSettings("{}", ProfilePreferences.GenerationSettings(0.2f, 2048))
        )
        val vm = viewModel().also { advanceUntilIdle() }
        vm.sendMessage("Hi")
        advanceUntilIdle()
        assertEquals(0.2f, engine.requests.single().sampling.temperature, 1e-6f)
    }

    @Test
    fun aNewChatStopsGenerationAndStartsCleanKeepingModelInfo() = runTest(dispatcher) {
        engine.hold = CompletableDeferred()
        val vm = viewModel().also { advanceUntilIdle() }
        val firstSession = vm.uiState.value.session!!.id
        vm.sendMessage("Hi")
        advanceUntilIdle()

        vm.startNewChat()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNotEquals(firstSession, state.session!!.id)
        assertTrue(state.turns.isEmpty())
        assertFalse(state.isGenerating)
        assertFalse(state.isStopped)
        assertTrue(state.hasChatModel)
    }

    @Test
    fun theDebugPromptCanBeShownAndHidden() = runTest(dispatcher) {
        val vm = viewModel().also { advanceUntilIdle() }
        vm.sendMessage("Hi")
        advanceUntilIdle()

        vm.showDebugPrompt()
        assertTrue(vm.uiState.value.isDebugPromptVisible)
        assertTrue(vm.uiState.value.debugPrompt!!.contains("Hi"))
        vm.hideDebugPrompt()
        assertFalse(vm.uiState.value.isDebugPromptVisible)
    }
}
