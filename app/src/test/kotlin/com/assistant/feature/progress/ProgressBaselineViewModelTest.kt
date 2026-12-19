package com.assistant.feature.progress

import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.plan.ItemKind
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.feature.baseline.NativeLanguageHint
import com.assistant.feature.plan.InMemoryLearningRepository
import com.assistant.testing.FakeLanguageProfileRepository
import com.assistant.testing.FakeProfileRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.NoEvaluations
import com.assistant.testing.storeFinishedBaseline
import com.assistant.testing.userProfileWithNativeLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** P3.5, HP5: Progress shows the weakness plan and the native-language hint only when they exist. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProgressBaselineViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val learning = InMemoryLearningRepository()
    private val recordings = FakeRecordingRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun create(profiles: FakeProfileRepository = FakeProfileRepository()) = ProgressViewModel(
        recordings, learning,
        loadWeaknessPlan = LoadWeaknessPlanUseCase(LoadBaselineUseCase(recordings, NoEvaluations), recordings, learning),
        profileRepository = profiles,
        languageProfiles = FakeLanguageProfileRepository()
    )

    @Test
    fun withoutABaselineThereIsNoWeaknessCard() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()

        assertNull(vm.uiState.value.weaknessPlan)
        assertNull(vm.uiState.value.nativeLanguageHint)
    }

    @Test
    fun aFinishedBaselineGivesTheWeaknessPlanAndTheLanguageHintWhenTheLensIsOn() = runTest(dispatcher) {
        storeFinishedBaseline(recordings, learning)
        val vm = create(FakeProfileRepository(userProfileWithNativeLanguage("te")))
        advanceUntilIdle()

        val plan = vm.uiState.value.weaknessPlan!!
        assertEquals(ItemKind.FILLERS, plan.open.single().kind)
        assertEquals(NativeLanguageHint("Telugu", setOf("grammar")), vm.uiState.value.nativeLanguageHint)
    }

    @Test
    fun noLanguageHintWhenTheFirstLanguageHasNoProfile() = runTest(dispatcher) {
        storeFinishedBaseline(recordings, learning)
        val vm = create(FakeProfileRepository(userProfileWithNativeLanguage("kn")))
        advanceUntilIdle()

        assertNull(vm.uiState.value.nativeLanguageHint)
    }
}
