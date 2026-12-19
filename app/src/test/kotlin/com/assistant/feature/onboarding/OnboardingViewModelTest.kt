package com.assistant.feature.onboarding

import com.assistant.domain.common.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.common.FocusArea
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.feature.goals.FakeLearningPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeProfileRepository : UserProfileRepository {
        val profile = MutableStateFlow<UserProfile?>(null)
        override fun getProfileFlow(): Flow<UserProfile?> = profile
        override suspend fun getProfile(): UserProfile? = profile.value
        override suspend fun saveProfile(profile: UserProfile) { this.profile.value = profile }
        override suspend fun clearAll() { profile.value = null }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun prioritiesStartWithBothTracksOnAndAnEvenSplit() = runTest(dispatcher) {
        val viewModel = OnboardingViewModel(FakeProfileRepository(), FakeLearningPreferencesRepository())
        advanceUntilIdle()
        assertEquals(LearningPreferences.DEFAULT, viewModel.uiState.value.priorities)
    }

    @Test
    fun anotherInstanceSeesOnboardingFinishedWithoutRestarting() = runTest(dispatcher) {
        // Regression (found on device 2026-12-06): the bottom bar's instance stayed "not onboarded"
        // until the app restarted, because it read the profile only once.
        val profiles = FakeProfileRepository()
        val screen = OnboardingViewModel(profiles, FakeLearningPreferencesRepository())
        val bar = OnboardingViewModel(profiles, FakeLearningPreferencesRepository())
        advanceUntilIdle()
        assertEquals(false, bar.uiState.value.isComplete)

        screen.onNameChanged("Sam")
        screen.completeOnboarding {}
        advanceUntilIdle()

        assertTrue(bar.uiState.value.isComplete)
    }

    @Test
    fun finishingOnboardingSavesTheChosenPrioritiesAndTheProfile() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        val priorities = FakeLearningPreferencesRepository()
        val viewModel = OnboardingViewModel(profiles, priorities)
        advanceUntilIdle()

        viewModel.onNameChanged("Sam")
        viewModel.onAreaShareChanged(FocusArea.STORYTELLING, 40)
        viewModel.onObjectiveChanged(LearningObjective.TELL_STORIES, true)
        var finished = false
        viewModel.completeOnboarding { finished = true }
        advanceUntilIdle()

        assertTrue(finished)
        assertEquals(true, profiles.profile.value?.isOnboarded)
        val saved = priorities.stored.value!!
        assertEquals(40, saved.forArea(FocusArea.STORYTELLING).weightPercent)
        assertEquals(100, saved.areas.sumOf { it.weightPercent })
        assertEquals(setOf(LearningObjective.TELL_STORIES), saved.forArea(FocusArea.STORYTELLING).objectives)
    }

    @Test
    fun theAboutYourEnglishAnswersAreSavedWithoutLosingOtherSettings() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        profiles.profile.value = com.assistant.domain.profile.UserProfile(
            name = "", goals = "",
            preferencesJson = com.assistant.domain.profile.ProfilePreferences.withRecordingConsent("{}", true)
        )
        val viewModel = OnboardingViewModel(profiles, FakeLearningPreferencesRepository())
        advanceUntilIdle()

        viewModel.onNameChanged("Sam")
        viewModel.onNativeLanguageChanged("te")
        viewModel.onOtherLanguageChanged("hi", true)
        viewModel.onEnglishUseChanged(com.assistant.domain.profile.EnglishUse.WORK, true)
        viewModel.completeOnboarding {}
        advanceUntilIdle()

        val json = profiles.profile.value!!.preferencesJson
        val about = com.assistant.domain.profile.ProfilePreferences.communicationProfile(json)
        assertEquals("te", about.nativeLanguage)
        assertEquals(setOf("hi"), about.otherLanguages)
        assertEquals(setOf(com.assistant.domain.profile.EnglishUse.WORK), about.englishUses)
        assertTrue(com.assistant.domain.profile.ProfilePreferences.hasRecordingConsent(json))
    }

    @Test
    fun skippingTheQuestionsLeavesTheProfileUnanswered() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        val viewModel = OnboardingViewModel(profiles, FakeLearningPreferencesRepository())
        advanceUntilIdle()
        viewModel.onNameChanged("Sam")
        viewModel.completeOnboarding {}
        advanceUntilIdle()

        val about = com.assistant.domain.profile.ProfilePreferences.communicationProfile(profiles.profile.value!!.preferencesJson)
        assertEquals(false, about.nativeLanguageAnswered)
        assertEquals(false, about.lensAvailable)
    }

    @Test
    fun aKilledAppResumesAtTheStepTheUserHadReached() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        val priorities = FakeLearningPreferencesRepository()
        val first = OnboardingViewModel(profiles, priorities)
        advanceUntilIdle()
        first.onNameChanged("Sam")
        first.onGoalsChanged("Interviews")
        first.onSpeakingGoalChanged(com.assistant.domain.profile.SpeakingGoal.entries.first(), true)
        first.nextStep()
        first.nextStep()
        first.nextStep()
        advanceUntilIdle()

        // The app is killed: a new instance reads what was stored.
        val resumed = OnboardingViewModel(profiles, priorities)
        advanceUntilIdle()

        val state = resumed.uiState.value
        assertEquals(4, state.step)
        assertEquals("Sam", state.name)
        assertEquals("Interviews", state.goals)
        assertTrue(state.canProceed)
        assertEquals(setOf(com.assistant.domain.profile.SpeakingGoal.entries.first()), state.about.speakingGoals)
        assertEquals(false, state.isComplete)
    }

    @Test
    fun theChosenPrioritiesAreKeptOncePastTheirStep() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        val priorities = FakeLearningPreferencesRepository()
        val first = OnboardingViewModel(profiles, priorities)
        advanceUntilIdle()
        first.onNameChanged("Sam")
        repeat(3) { first.nextStep() }
        first.onAreaShareChanged(FocusArea.STORYTELLING, 40)
        first.nextStep()
        advanceUntilIdle()

        val resumed = OnboardingViewModel(profiles, priorities)
        advanceUntilIdle()
        assertEquals(5, resumed.uiState.value.step)
        assertEquals(first.uiState.value.priorities, resumed.uiState.value.priorities)
    }

    @Test
    fun prioritiesAreNotSavedBeforeTheirStepIsPassed() = runTest(dispatcher) {
        val priorities = FakeLearningPreferencesRepository()
        val viewModel = OnboardingViewModel(FakeProfileRepository(), priorities)
        advanceUntilIdle()
        viewModel.onNameChanged("Sam")
        viewModel.nextStep()
        viewModel.nextStep()
        advanceUntilIdle()
        assertEquals(null, priorities.get())
    }

    @Test
    fun stepsStopAtTheLastOne() = runTest(dispatcher) {
        val viewModel = OnboardingViewModel(FakeProfileRepository(), FakeLearningPreferencesRepository())
        advanceUntilIdle()
        repeat(8) { viewModel.nextStep() }
        assertEquals(LAST_STEP, viewModel.uiState.value.step)
    }

    @Test
    fun aFinishedOnboardingIsNotResumedAndItsProfileIsNotTouchedByStepChanges() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        profiles.profile.value = UserProfile(name = "Sam", goals = "", isOnboarded = true, preferencesJson = "{\"onboardingStep\":3}")
        val viewModel = OnboardingViewModel(profiles, FakeLearningPreferencesRepository())
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.step)
        assertTrue(viewModel.uiState.value.isComplete)
        viewModel.nextStep()
        advanceUntilIdle()
        assertEquals("{\"onboardingStep\":3}", profiles.profile.value?.preferencesJson)
    }

    @Test
    fun aStoredStepBeyondTheLastIsKeptWithinTheSteps() = runTest(dispatcher) {
        val profiles = FakeProfileRepository()
        profiles.profile.value = UserProfile(name = "Sam", goals = "", preferencesJson = "{\"onboardingStep\":99}")
        val viewModel = OnboardingViewModel(profiles, FakeLearningPreferencesRepository())
        advanceUntilIdle()
        assertEquals(LAST_STEP, viewModel.uiState.value.step)
    }
}
