package com.assistant.feature.plan

import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.LearningTrack
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.ActivityType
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = ReviewCard.DAY_MS
    private val now = 100 * day + 8 * 60 * 60 * 1000L

    private val learning = InMemoryLearningRepository().apply {
        attempts.value = listOf(
            ExerciseAttempt("h1", "explain_60s", completedAt = now - 2 * day),
            ExerciseAttempt("h2", "explain_120s", completedAt = now - 2 * day)
        )
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun create(preferences: LearningPreferences? = null) =
        PlanViewModel(learning, learningPreferencesRepository = FakeLearningPreferencesRepository(preferences)).apply {
            clock = { now }
            zone = ZoneOffset.UTC
        }

    @Test
    fun showsSevenDaysWithTheDailyBudget() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(7, state.plan!!.days.size)
        assertEquals(LearningPreferences.DEFAULT.tracks.filter { it.enabled }.sumOf { it.preferredMinutes }, state.dailyMinutes)
    }

    @Test
    fun aDrillDoneTodayIsTickedWhenItsAttemptArrives() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()
        val drill = vm.uiState.value.plan!!.days.first().items.first { it.activity.type == ActivityType.DRILL }.activity

        learning.recordExerciseAttempt(ExerciseAttempt("t", drill.exerciseId!!, completedAt = now - 60_000))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.plan!!.days.first().items.first { it.activity.id == drill.id }.done)
    }

    @Test
    fun aDisabledTrackIsLeftOutOfTheWeek() = runTest(dispatcher) {
        val vm = create(LearningPreferences.DEFAULT.withTrackEnabled(LearningTrack.INTERVIEW, false))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.plan!!.days.flatMap { it.items }.none { it.activity.track == LearningTrack.INTERVIEW })
    }
}
