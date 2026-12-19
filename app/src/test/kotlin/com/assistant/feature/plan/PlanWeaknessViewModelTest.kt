package com.assistant.feature.plan

import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.plan.ChangeDirection
import com.assistant.domain.plan.ItemKind
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.metrics.AcousticMetrics
import com.assistant.domain.speech.metrics.FluencyMetrics
import com.assistant.domain.speech.metrics.LoudnessMetrics
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.PaceMetrics
import com.assistant.domain.speech.metrics.PauseMetrics
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.feature.goals.FakeLearningPreferencesRepository
import com.assistant.testing.FakeRecordingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
import java.time.ZoneOffset

/** P3.4: the weakness plan on the Plan screen (PLAN.md WP1–WP8). */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanWeaknessViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = ReviewCard.DAY_MS
    private val now = 20 * day + 8 * 60 * 60 * 1000L
    private val learning = InMemoryLearningRepository()
    private val recordings = FakeRecordingRepository()

    private val evaluations = object : EvaluationRepository {
        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun getAssessment(id: String): AssessmentRecord? = null
        override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<AssessmentRecord>()
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
        override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<AssessmentRecord>()
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun report(fillers: Double, wpm: Double = 140.0) = SpeechReport(
        pace = Measured(PaceMetrics(60.0, 55.0, 120, wpm, wpm + 10, emptyList(), 0.1, wpm - 10, wpm + 10, 5.0), MetricConfidence.HIGH),
        pauses = Measured(PauseMetrics(5, 400.0, 900, 5.0, 0.1, 3, 2, 0, emptyList()), MetricConfidence.HIGH),
        fluency = Measured(FluencyMetrics(2, 0, 0, 0, 2.0, fillers, emptyList()), MetricConfidence.HIGH),
        acoustics = Measured(AcousticMetrics(null, LoudnessMetrics(-20.0, 3.0, -35.0, -12.0), 200.0, 0.3, emptyList()), MetricConfidence.HIGH),
        observations = emptyList(), positives = emptyList(), improvementAreas = emptyList()
    )

    private suspend fun record(id: String, at: Long, fillers: Double) {
        recordings.saveRecording(
            RecordingItem(id = id, filePath = "", durationMs = 60_000L, createdAt = at),
            listOf(AsrWord("hello", 0, 100)), report(fillers), "asr", PracticeSessions.sessionIdFor(id)
        )
    }

    /** A finished baseline at 1 000 ms whose fillers are high, so "fillers" becomes a plan item. */
    private suspend fun finishedBaseline(fillers: Double = 8.0) {
        BaselineTasks.ALL.forEachIndexed { i, task ->
            record("base$i", 1_000L + i, fillers)
            learning.recordExerciseAttempt(ExerciseAttempt("ba$i", task.id, PracticeSessions.sessionIdFor("base$i"), 1_000L + i))
        }
    }

    private fun create() = PlanViewModel(
        learning,
        learningPreferencesRepository = FakeLearningPreferencesRepository(LearningPreferences.DEFAULT),
        loadWeaknessPlan = LoadWeaknessPlanUseCase(LoadBaselineUseCase(recordings, evaluations), recordings, learning)
    ).apply {
        clock = { now }
        zone = ZoneOffset.UTC
    }

    @Test
    fun withoutABaselineThePlanIsAsItWasAndThereAreNoWeaknessItems() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(7, state.plan!!.days.size)
        assertNull(state.weaknessPlan)
        assertNull(state.since)
        assertFalse(state.reviewDue)
    }

    @Test
    fun aBaselineWeaknessBecomesAnItemAndItsDrillIsPlannedWithAMeasuredReason() = runTest(dispatcher) {
        finishedBaseline()
        val vm = create()
        advanceUntilIdle()

        val state = vm.uiState.value
        val item = state.weaknessPlan!!.open.single()
        assertEquals(ItemKind.FILLERS, item.kind)
        assertEquals(8.0, item.baselineValue, 1e-9)
        assertNull("no recordings since the baseline yet", item.current)
        val reasons = state.plan!!.days.flatMap { it.items }.map { it.reason }
        assertTrue(reasons.any { it == RecommendationReason.PlanItem("fillers", measured = true) })
        assertTrue("the baseline is over a week old by now", state.reviewDue)
    }

    @Test
    fun timeTodayChangesTodayOnlyAndIsNotSaved() = runTest(dispatcher) {
        finishedBaseline()
        val vm = create()
        advanceUntilIdle()
        val usual = vm.uiState.value.plan!!

        vm.selectTodayMinutes(30)
        advanceUntilIdle()
        val long = vm.uiState.value
        assertEquals(30, long.todayMinutes)
        assertTrue(long.plan!!.days.first().items.size > usual.days.first().items.size)
        val budget = com.assistant.domain.learning.adaptive.LearningPlanner.dailyBudget(LearningPreferences.DEFAULT)
        long.plan!!.days.drop(1).forEach { assertTrue("only today takes the chosen time", it.items.size == 1 || it.plannedMinutes <= budget) }

        vm.selectTodayMinutes(null)
        advanceUntilIdle()
        assertEquals(usual, vm.uiState.value.plan)
    }

    @Test
    fun sinceYourLastPracticeShowsAMeasuredImprovementOnlyWithEnoughRecordings() = runTest(dispatcher) {
        finishedBaseline()
        val vm = create()
        advanceUntilIdle()
        assertNull("no practice since the baseline yet", vm.uiState.value.since)

        record("p1", 2 * day, 8.0)
        record("p2", 3 * day, 7.0)
        record("p3", 4 * day, 6.0)
        learning.recordExerciseAttempt(ExerciseAttempt("pa", "no_fillers", PracticeSessions.sessionIdFor("p3"), 4 * day))
        advanceUntilIdle()
        assertTrue("three recordings but no earlier value to compare with", vm.uiState.value.since!!.changes.isEmpty())

        record("p4", 5 * day, 2.0)
        record("p5", 5 * day + 3_600_000L, 2.0)
        learning.recordExerciseAttempt(ExerciseAttempt("pb", "no_fillers", PracticeSessions.sessionIdFor("p5"), 5 * day + 3_600_000L))
        advanceUntilIdle()

        val since = vm.uiState.value.since!!
        assertEquals(5 * day + 3_600_000L, since.lastPracticeAt)
        assertEquals(ChangeDirection.IMPROVED, since.changes.single().direction)
        assertNotNull(vm.uiState.value.weaknessPlan)
    }
}
