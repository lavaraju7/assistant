package com.assistant.feature.home

import com.assistant.domain.attempt.LoadRecentAttemptsUseCase
import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.Milestone
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.domain.profile.UserProfile
import com.assistant.feature.plan.InMemoryLearningRepository
import com.assistant.testing.FakeProfileRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.InMemoryRecommendationChoices
import com.assistant.testing.InMemorySessionRepository
import com.assistant.testing.NoEvaluations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class EngagementViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day + 10 * 60 * 60 * 1000L

    private val learning = InMemoryLearningRepository()
    private val sessions = InMemorySessionRepository()
    private val recordings = FakeRecordingRepository()
    private val profiles = FakeProfileRepository(UserProfile(name = "A", goals = ""))

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun create() = EngagementViewModel(
        learning, sessions, InMemoryRecommendationChoices(), profiles,
        LoadRecentAttemptsUseCase(recordings, NoEvaluations, sessions),
        LoadWeaknessPlanUseCase(LoadBaselineUseCase(recordings, NoEvaluations), recordings, learning)
    ).apply {
        clock = { now }
        zone = ZoneOffset.UTC
    }

    @Test
    fun aClosedSummaryAndMilestoneDoNotComeBack() = runTest(dispatcher) {
        learning.recordExerciseAttempt(ExerciseAttempt("a", "explain_60s", null, now - day))
        val vm = create()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.summary)
        assertEquals(listOf(Milestone.FIRST_RECORDING), vm.uiState.value.milestones.map { it.milestone })

        vm.dismissSummary()
        vm.dismissMilestones()
        advanceUntilIdle()
        val again = create()
        advanceUntilIdle()

        assertNull(again.uiState.value.summary)
        assertTrue(again.uiState.value.milestones.isEmpty())
    }
}
