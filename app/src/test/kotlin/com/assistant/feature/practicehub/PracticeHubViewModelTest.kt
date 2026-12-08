package com.assistant.feature.practicehub

import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.installedModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** PRAGMA_FINDINGS G3: the Practice tab enables chat modes only with a usable chat model. */
@OptIn(ExperimentalCoroutinesApi::class)
class PracticeHubViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun chatModesFollowTheInstalledChatModel() = runTest(dispatcher) {
        val models = FakeModelRepository()
        val vm = PracticeHubViewModel(models)
        assertTrue(vm.uiState.value.isLoading)
        val collector = backgroundScope.launch { vm.uiState.collect {} }

        advanceUntilIdle()
        assertEquals(PracticeHubUiState(hasChatModel = false, isLoading = false), vm.uiState.value)

        models.models.value = listOf(installedModel(ModelRole.CHAT, status = ModelStatus.DOWNLOADING))
        advanceUntilIdle()
        assertEquals("a model still downloading does not count", false, vm.uiState.value.hasChatModel)

        models.models.value = listOf(installedModel(ModelRole.ASR), installedModel(ModelRole.CHAT))
        advanceUntilIdle()
        assertEquals(true, vm.uiState.value.hasChatModel)

        models.models.value = listOf(installedModel(ModelRole.EMBEDDING))
        advanceUntilIdle()
        assertEquals(false, vm.uiState.value.hasChatModel)
        collector.cancel()
    }

    @Test
    fun theSmallerFallbackChatModelIsEnough() = runTest(dispatcher) {
        val vm = PracticeHubViewModel(FakeModelRepository(listOf(installedModel(ModelRole.CHAT_FALLBACK))))
        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertEquals(true, vm.uiState.value.hasChatModel)
    }
}
