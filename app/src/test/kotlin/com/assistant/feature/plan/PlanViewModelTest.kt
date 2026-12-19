package com.assistant.feature.plan

import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.common.FocusArea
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

    private val choices = com.assistant.testing.InMemoryRecommendationChoices()

    private fun create(preferences: LearningPreferences? = null) =
        PlanViewModel(learning, learningPreferencesRepository = FakeLearningPreferencesRepository(preferences), choiceRepository = choices).apply {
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
        assertEquals(com.assistant.domain.learning.adaptive.LearningPlanner.dailyBudget(LearningPreferences.DEFAULT), state.dailyMinutes)
    }

    @Test
    fun skippingTodaysItemRemovesItFromTodayAndRecordsWhy() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()
        val item = vm.uiState.value.plan!!.days.first().items.first()

        vm.skipToday(item.activity, item)
        advanceUntilIdle()

        val today = vm.uiState.value.plan!!.days.first().items.map { it.activity.id }
        assertFalse(item.activity.id in today)
        val saved = choices.choices.value.single()
        assertEquals(com.assistant.domain.learning.ChoiceKind.SKIPPED_IN_PLAN, saved.kind)
        assertEquals(item.activity.id, saved.activityId)
        assertEquals(com.assistant.domain.learning.RecommendationChoices.reasonKey(item.reason), saved.reasonKey)
    }

    @Test
    fun movingTodaysItemPutsItFirstTomorrow() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()
        val item = vm.uiState.value.plan!!.days.first().items.first()

        vm.moveToTomorrow(item.activity, item)
        advanceUntilIdle()

        val days = vm.uiState.value.plan!!.days
        assertFalse(item.activity.id in days[0].items.map { it.activity.id })
        assertEquals(item.activity.id, days[1].items.first().activity.id)
    }

    @Test
    fun startingAnItemIsRememberedAndKeepsItInThePlan() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()
        val item = vm.uiState.value.plan!!.days.first().items.first()

        vm.started(item.activity, item)
        advanceUntilIdle()

        assertEquals(com.assistant.domain.learning.ChoiceKind.STARTED, choices.choices.value.single().kind)
        assertEquals(item.activity.id, vm.uiState.value.plan!!.days.first().items.first().activity.id)
    }

    @Test
    fun changingTheDailyTimeRebuildsThePlanAtOnce() = runTest(dispatcher) {
        val prefs = MutableStateFlow<LearningPreferences?>(LearningPreferences.DEFAULT)
        val vm = PlanViewModel(learning, learningPreferencesRepository = object : com.assistant.domain.learning.LearningPreferencesRepository {
            override fun observe() = prefs
            override suspend fun get() = prefs.value
            override suspend fun save(preferences: LearningPreferences): com.assistant.domain.common.DomainResult<Unit> {
                prefs.value = preferences
                return com.assistant.domain.common.DomainResult.Success(Unit)
            }
        }).apply { clock = { now }; zone = ZoneOffset.UTC }
        advanceUntilIdle()
        val before = vm.uiState.value.dailyMinutes

        prefs.value = LearningPreferences.DEFAULT.withPreferredMinutes(com.assistant.domain.common.FocusArea.CLARITY_STRUCTURE, 30)
            .withPreferredMinutes(com.assistant.domain.common.FocusArea.STORYTELLING, 30)
            .withPreferredMinutes(com.assistant.domain.common.FocusArea.DELIVERY, 30)
            .withPreferredMinutes(com.assistant.domain.common.FocusArea.LANGUAGE, 30)
        advanceUntilIdle()

        assertEquals(30, vm.uiState.value.dailyMinutes)
        assertTrue(vm.uiState.value.dailyMinutes != before)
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
    fun aDisabledAreaIsLeftOutOfTheWeek() = runTest(dispatcher) {
        val vm = create(LearningPreferences.DEFAULT.withAreaEnabled(FocusArea.DELIVERY, false))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.plan!!.days.flatMap { it.items }.none { it.activity.area == FocusArea.DELIVERY })
    }
}
