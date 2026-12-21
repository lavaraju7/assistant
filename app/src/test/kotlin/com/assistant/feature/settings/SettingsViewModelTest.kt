package com.assistant.feature.settings

import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.common.DomainResult
import com.assistant.domain.profile.ExportSummary
import com.assistant.domain.profile.PersonalDataManager
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.testing.FakeProfileRepository
import com.assistant.testing.FakeSpeechSettingsRepository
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
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** PRAGMA_FINDINGS G3: Settings loads and saves the profile, forwards speech settings, exports and resets. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val speech = FakeSpeechSettingsRepository()

    private class FakePersonalData(var exportResult: DomainResult<ExportSummary>) : PersonalDataManager {
        var exportedTo: OutputStream? = null
        var deleted = false
        override suspend fun exportAllToZip(outputStream: OutputStream): DomainResult<ExportSummary> {
            exportedTo = outputStream
            return exportResult
        }
        override suspend fun deleteEverything(): DomainResult<Unit> { deleted = true; return DomainResult.Success(Unit) }
    }

    private val personalData = FakePersonalData(DomainResult.Success(ExportSummary(3, 10, 4, 2, 1, 5, 6)))

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun savedProfile() = UserProfile(
        name = "Asha", goals = "Speak clearly", isOnboarded = true,
        preferencesJson = ProfilePreferences.withRecordingConsent(
            ProfilePreferences.withGenerationSettings("{}", ProfilePreferences.GenerationSettings(0.3f, 2048)), true
        )
    )

    private fun viewModel(profiles: FakeProfileRepository) = SettingsViewModel(profiles, speech, personalData)

    @Test
    fun loadsTheProfileAndItsGenerationSettings() = runTest(dispatcher) {
        val vm = viewModel(FakeProfileRepository(savedProfile())).also { advanceUntilIdle() }
        val state = vm.uiState.value
        assertEquals("Asha", state.name)
        assertEquals("Speak clearly", state.goals)
        assertEquals(0.3f, state.temperature, 1e-6f)
        assertEquals(2048, state.contextLength)
    }

    @Test
    fun withNoProfileTheDefaultsStay() = runTest(dispatcher) {
        val state = viewModel(FakeProfileRepository(null)).also { advanceUntilIdle() }.uiState.value
        assertEquals("", state.name)
        assertEquals(SettingsUiState().temperature, state.temperature, 1e-6f)
    }

    @Test
    fun savingTrimsTextAndKeepsOtherPreferences() = runTest(dispatcher) {
        val profiles = FakeProfileRepository(savedProfile())
        val vm = viewModel(profiles).also { advanceUntilIdle() }

        vm.onNameChanged("  Asha R  ")
        vm.onGoalsChanged(" Interviews ")
        vm.onTemperatureChanged(0.9f)
        vm.onContextLengthChanged(8192)
        assertFalse(vm.uiState.value.isSaved)
        vm.saveProfile()
        advanceUntilIdle()

        val saved = profiles.profile.value!!
        assertEquals("Asha R", saved.name)
        assertEquals("Interviews", saved.goals)
        assertEquals(ProfilePreferences.GenerationSettings(0.9f, 8192), ProfilePreferences.generationSettings(saved.preferencesJson))
        assertTrue("recording consent must survive a settings save", ProfilePreferences.hasRecordingConsent(saved.preferencesJson))
        assertTrue(saved.isOnboarded)
        assertTrue(vm.uiState.value.isSaved)

        vm.onNameChanged("Changed")
        assertFalse("editing again clears the saved mark", vm.uiState.value.isSaved)
    }

    @Test
    fun advancedSettingsAreKeptAtOnceWithoutSavingTheProfileText() = runTest(dispatcher) {
        val profiles = FakeProfileRepository(savedProfile())
        val vm = viewModel(profiles).also { advanceUntilIdle() }

        vm.onNameChanged("Unsaved name")
        vm.onTemperatureChanged(1.1f)
        vm.onContextLengthChanged(8192)
        advanceUntilIdle()

        val stored = profiles.profile.value!!
        assertEquals(ProfilePreferences.GenerationSettings(1.1f, 8192), ProfilePreferences.generationSettings(stored.preferencesJson))
        assertEquals("the profile text still waits for Save", "Asha", stored.name)
        assertTrue(ProfilePreferences.hasRecordingConsent(stored.preferencesJson))
    }

    @Test
    fun theThemeChoiceIsLoadedAndKeptAtOnce() = runTest(dispatcher) {
        val profiles = FakeProfileRepository(savedProfile())
        val vm = viewModel(profiles).also { advanceUntilIdle() }
        assertEquals(com.assistant.domain.profile.ThemeChoice.DEFAULT, vm.uiState.value.themeChoice)

        vm.onThemeChosen(com.assistant.domain.profile.ThemeChoice.DARK)
        advanceUntilIdle()

        assertEquals(com.assistant.domain.profile.ThemeChoice.DARK, vm.uiState.value.themeChoice)
        val stored = profiles.profile.value!!
        assertEquals(com.assistant.domain.profile.ThemeChoice.DARK, ProfilePreferences.themeChoice(stored.preferencesJson))
        assertTrue(ProfilePreferences.hasRecordingConsent(stored.preferencesJson))
        assertEquals(com.assistant.domain.profile.ThemeChoice.DARK, viewModel(profiles).also { advanceUntilIdle() }.uiState.value.themeChoice)
    }

    @Test
    fun theFocusModeDefaultIsKeptAndKeepsOtherPreferences() = runTest(dispatcher) {
        val profiles = FakeProfileRepository(savedProfile())
        val vm = viewModel(profiles).also { advanceUntilIdle() }
        assertFalse(vm.uiState.value.focusMode)

        vm.onFocusModeChosen(true)
        advanceUntilIdle()

        val stored = profiles.profile.value!!
        assertTrue(ProfilePreferences.focusMode(stored.preferencesJson))
        assertTrue(ProfilePreferences.hasRecordingConsent(stored.preferencesJson))
        assertTrue(viewModel(profiles).also { advanceUntilIdle() }.uiState.value.focusMode)
    }

    @Test
    fun speakingTargetsAreKeptWhenTheSliderIsLetGoAndCanBeReset() = runTest(dispatcher) {
        val profiles = FakeProfileRepository(savedProfile())
        val vm = viewModel(profiles).also { advanceUntilIdle() }
        assertEquals(com.assistant.domain.profile.SpeakingTargets.DEFAULT, vm.uiState.value.speakingTargets)

        // A pace range narrower than 10 is widened; moving alone stores nothing.
        vm.onSpeakingTargetsChanged(140.0, 142.0, 4.5)
        advanceUntilIdle()
        assertEquals(com.assistant.domain.profile.SpeakingTargets(140.0, 150.0, 4.5), vm.uiState.value.speakingTargets)
        assertEquals(com.assistant.domain.profile.SpeakingTargets.DEFAULT, ProfilePreferences.speakingTargets(profiles.profile.value!!.preferencesJson))

        vm.saveSpeakingTargets()
        advanceUntilIdle()
        assertEquals(com.assistant.domain.profile.SpeakingTargets(140.0, 150.0, 4.5), ProfilePreferences.speakingTargets(profiles.profile.value!!.preferencesJson))

        vm.resetSpeakingTargets()
        advanceUntilIdle()
        assertEquals(com.assistant.domain.profile.SpeakingTargets.DEFAULT, ProfilePreferences.speakingTargets(profiles.profile.value!!.preferencesJson))
    }

    @Test
    fun theUsualPaceIsShownFromFiveMeasuredRecordings() = runTest(dispatcher) {
        val recordings = com.assistant.testing.FakeRecordingRepository()
        repeat(5) { i ->
            recordings.saveRecording(
                com.assistant.domain.speech.RecordingItem(id = "r$i", filePath = "", durationMs = 60_000L, createdAt = 1_000L + i),
                emptyList(), com.assistant.testing.speechReport(fillers = 2.0, wpm = 150.0), "asr", null
            )
        }
        val vm = SettingsViewModel(FakeProfileRepository(savedProfile()), speech, personalData, recordings)
        advanceUntilIdle()
        assertEquals(150.0, vm.uiState.value.usualSpeaking!!.medianWpm, 0.0)
        assertEquals(5, vm.uiState.value.usualSpeaking!!.recordings)
    }

    @Test
    fun speechSettingsAreShownAndChangesAreForwarded() = runTest(dispatcher) {
        val vm = viewModel(FakeProfileRepository(savedProfile())).also { advanceUntilIdle() }

        vm.setAudioRetentionPolicy(AudioRetentionPolicy.THIRTY_DAYS)
        vm.setLiveCoachLevel(LiveCoachLevel.OFF)
        vm.setLiveCoachVibration(true)
        vm.addUnambiguousFiller("um")
        vm.addContextDependentFiller("you know")
        vm.removeFiller("like")
        vm.resetFillerLexicon()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(AudioRetentionPolicy.THIRTY_DAYS, state.audioRetentionPolicy)
        assertEquals(LiveCoachLevel.OFF, state.liveCoachLevel)
        assertTrue(state.liveCoachVibration)
        assertEquals(listOf("addUnambiguous:um", "addContextDependent:you know", "remove:like", "reset"), speech.calls)
    }

    @Test
    fun exportWritesToTheChosenStreamAndSummarisesIt() = runTest(dispatcher) {
        val vm = viewModel(FakeProfileRepository(savedProfile())).also { advanceUntilIdle() }
        val stream = ByteArrayOutputStream()

        vm.exportAllData { stream }
        advanceUntilIdle()

        assertEquals(stream, personalData.exportedTo)
        assertFalse(vm.uiState.value.isExporting)
        assertEquals(UiText.of(R.string.settings_export_done, 3, 2, 4, 1), vm.uiState.value.exportStatusMessage)
    }

    @Test
    fun exportFailuresAndAnUnopenableDestinationAreReported() = runTest(dispatcher) {
        val vm = viewModel(FakeProfileRepository(savedProfile())).also { advanceUntilIdle() }

        vm.exportAllData { null }
        advanceUntilIdle()
        assertEquals(UiText.of(R.string.settings_export_cannot_open), vm.uiState.value.exportStatusMessage)
        assertEquals(null, personalData.exportedTo)

        personalData.exportResult = DomainResult.Failure("Disk full")
        vm.exportAllData { ByteArrayOutputStream() }
        advanceUntilIdle()
        assertEquals(UiText.Plain("Disk full"), vm.uiState.value.exportStatusMessage)
        assertFalse(vm.uiState.value.isExporting)
    }

    @Test
    fun resetDeletesEverythingThenCallsBack() = runTest(dispatcher) {
        val vm = viewModel(FakeProfileRepository(savedProfile())).also { advanceUntilIdle() }
        var called = false

        vm.resetAllData { called = personalData.deleted }
        advanceUntilIdle()

        assertTrue("callback runs after deletion", called)
        assertTrue(vm.uiState.value.isReset)
    }
}
