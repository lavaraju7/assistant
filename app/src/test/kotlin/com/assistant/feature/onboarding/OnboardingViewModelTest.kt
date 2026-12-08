package com.assistant.feature.onboarding

import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningTrack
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
        viewModel.onCommunicationShareChanged(40)
        viewModel.onObjectiveChanged(LearningObjective.TECHNICAL_INTERVIEWS, true)
        var finished = false
        viewModel.completeOnboarding { finished = true }
        advanceUntilIdle()

        assertTrue(finished)
        assertEquals(true, profiles.profile.value?.isOnboarded)
        val saved = priorities.stored.value!!
        assertEquals(40, saved.forTrack(LearningTrack.COMMUNICATION).weightPercent)
        assertEquals(60, saved.forTrack(LearningTrack.INTERVIEW).weightPercent)
        assertEquals(setOf(LearningObjective.TECHNICAL_INTERVIEWS), saved.interview.objectives)
    }
}
