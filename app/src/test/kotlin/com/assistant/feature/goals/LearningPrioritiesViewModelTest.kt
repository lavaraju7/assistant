package com.assistant.feature.goals

import com.assistant.domain.common.DomainResult
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.common.FocusArea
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
        val saved = LearningPreferences.DEFAULT.withWeight(FocusArea.DELIVERY, 70)
        val viewModel = LearningPrioritiesViewModel(FakeLearningPreferencesRepository(saved))
        advanceUntilIdle()
        assertEquals(saved, viewModel.uiState.value.preferences)
    }

    @Test
    fun editsChangeOnlyTheScreenUntilSaved() = runTest(dispatcher) {
        val repository = FakeLearningPreferencesRepository()
        val viewModel = LearningPrioritiesViewModel(repository)
        advanceUntilIdle()

        viewModel.onAreaShareChanged(FocusArea.CLARITY_STRUCTURE, 55)
        viewModel.onObjectiveChanged(LearningObjective.STRUCTURE_ANSWERS, true)
        viewModel.onPreferredMinutesChanged(FocusArea.LANGUAGE, 15)
        viewModel.onAreaEnabledChanged(FocusArea.LANGUAGE, false)

        val prefs = viewModel.uiState.value.preferences
        assertTrue(prefs.isValid)
        assertEquals(55, prefs.forArea(FocusArea.CLARITY_STRUCTURE).weightPercent)
        assertFalse(prefs.forArea(FocusArea.LANGUAGE).enabled)
        assertEquals(setOf(LearningObjective.STRUCTURE_ANSWERS), prefs.forArea(FocusArea.CLARITY_STRUCTURE).objectives)
        assertNull("nothing stored before Save", repository.stored.value)
    }

    @Test
    fun saveStoresThePreferencesAndMarksSaved() = runTest(dispatcher) {
        val repository = FakeLearningPreferencesRepository()
        val viewModel = LearningPrioritiesViewModel(repository)
        advanceUntilIdle()
        viewModel.onAreaShareChanged(FocusArea.STORYTELLING, 40)

        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(40, repository.stored.value?.forArea(FocusArea.STORYTELLING)?.weightPercent)
        assertEquals(100, repository.stored.value?.areas?.sumOf { it.weightPercent })
    }

    @Test
    fun theLastAreaCannotBeTurnedOff() = runTest(dispatcher) {
        val viewModel = LearningPrioritiesViewModel(FakeLearningPreferencesRepository())
        advanceUntilIdle()
        FocusArea.entries.forEach { viewModel.onAreaEnabledChanged(it, false) }
        assertEquals(1, viewModel.uiState.value.preferences.areas.count { it.enabled })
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
