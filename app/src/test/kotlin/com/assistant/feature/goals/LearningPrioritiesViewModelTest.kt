package com.assistant.feature.goals

import com.assistant.domain.common.DomainResult
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningTrack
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** In-memory repository that validates like the real one. */
class FakeLearningPreferencesRepository(initial: LearningPreferences? = null) : LearningPreferencesRepository {
    val stored = MutableStateFlow(initial)
    override fun observe(): Flow<LearningPreferences?> = stored
    override suspend fun get(): LearningPreferences? = stored.value
    override suspend fun save(preferences: LearningPreferences): DomainResult<Unit> {
        if (!preferences.isValid) return DomainResult.Failure("invalid: ${preferences.problems()}")
        stored.value = preferences
        return DomainResult.Success(Unit)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LearningPrioritiesViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun nothingSavedShowsTheDefaults() = runTest(dispatcher) {
        val viewModel = LearningPrioritiesViewModel(FakeLearningPreferencesRepository())
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(LearningPreferences.DEFAULT, viewModel.uiState.value.preferences)
    }

    @Test
    fun savedPreferencesAreLoaded() = runTest(dispatcher) {
        val saved = LearningPreferences.DEFAULT.withWeight(LearningTrack.INTERVIEW, 70)
        val viewModel = LearningPrioritiesViewModel(FakeLearningPreferencesRepository(saved))
        advanceUntilIdle()
        assertEquals(saved, viewModel.uiState.value.preferences)
    }

    @Test
    fun editsChangeOnlyTheScreenUntilSaved() = runTest(dispatcher) {
        val repository = FakeLearningPreferencesRepository()
        val viewModel = LearningPrioritiesViewModel(repository)
        advanceUntilIdle()

        viewModel.onCommunicationShareChanged(60)
        viewModel.onObjectiveChanged(LearningObjective.STRUCTURE_ANSWERS, true)
        viewModel.onPreferredMinutesChanged(LearningTrack.INTERVIEW, 15)
        viewModel.onTrackEnabledChanged(LearningTrack.INTERVIEW, false)

        val prefs = viewModel.uiState.value.preferences
        assertEquals(100, prefs.communication.weightPercent)
        assertFalse(prefs.interview.enabled)
        assertEquals(setOf(LearningObjective.STRUCTURE_ANSWERS), prefs.communication.objectives)
        assertNull("nothing stored before Save", repository.stored.value)
    }

    @Test
    fun saveStoresThePreferencesAndMarksSaved() = runTest(dispatcher) {
        val repository = FakeLearningPreferencesRepository()
        val viewModel = LearningPrioritiesViewModel(repository)
        advanceUntilIdle()
        viewModel.onCommunicationShareChanged(30)

        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(30, repository.stored.value?.communication?.weightPercent)
        assertEquals(70, repository.stored.value?.interview?.weightPercent)
    }

    @Test
    fun theLastTrackCannotBeTurnedOff() = runTest(dispatcher) {
        val viewModel = LearningPrioritiesViewModel(FakeLearningPreferencesRepository())
        advanceUntilIdle()
        viewModel.onTrackEnabledChanged(LearningTrack.INTERVIEW, false)
        viewModel.onTrackEnabledChanged(LearningTrack.COMMUNICATION, false)
        assertTrue(viewModel.uiState.value.preferences.communication.enabled)
    }

    @Test
    fun aRefusedSaveShowsAnErrorAndStaysOpen() = runTest(dispatcher) {
        val refusing = object : LearningPreferencesRepository {
            override fun observe(): Flow<LearningPreferences?> = MutableStateFlow(null)
            override suspend fun get(): LearningPreferences? = null
            override suspend fun save(preferences: LearningPreferences) = DomainResult.Failure("disk full")
        }
        val viewModel = LearningPrioritiesViewModel(refusing)
        advanceUntilIdle()

        viewModel.save()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSaved)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }
}
