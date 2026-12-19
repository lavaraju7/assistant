package com.assistant.feature.howitsgoing

import com.assistant.domain.attempt.FourWeekResult
import com.assistant.domain.attempt.LoadRecentAttemptsUseCase
import com.assistant.domain.attempt.NotEnoughEvidence
import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.learning.ChoiceKind
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.RecommendationChoice
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.feature.plan.InMemoryLearningRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.InMemoryRecommendationChoices
import com.assistant.testing.InMemorySessionRepository
import com.assistant.testing.NoEvaluations
import com.assistant.testing.speechReport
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class HowItsGoingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day + 10 * 60 * 60 * 1000L

    private val learning = InMemoryLearningRepository()
    private val sessions = InMemorySessionRepository()
    private val recordings = FakeRecordingRepository()
    private val choices = InMemoryRecommendationChoices()
    private val words = List(40) { AsrWord("word$it", it * 100L, it * 100L + 80) }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun create() = HowItsGoingViewModel(
        learning, sessions, choices,
        LoadRecentAttemptsUseCase(recordings, NoEvaluations, sessions),
        LoadWeaknessPlanUseCase(LoadBaselineUseCase(recordings, NoEvaluations), recordings, learning)
    ).apply {
        clock = { now }
        zone = ZoneOffset.UTC
    }

    private suspend fun attempt(id: String, exercise: String, daysAgo: Int, fillers: Double = 2.0, wpm: Double = 140.0) {
        val at = now - daysAgo * day
        recordings.saveRecording(
            RecordingItem(id = id, filePath = "", durationMs = 60_000L, createdAt = at),
            words, speechReport(fillers = fillers, wpm = wpm), "asr", PracticeSessions.sessionIdFor(id)
        )
        sessions.saveSession(PracticeSessions.create(id, exercise, at, at + 1))
        learning.recordExerciseAttempt(ExerciseAttempt("att-$id", exercise, PracticeSessions.sessionIdFor(id), at))
    }

    @Test
    fun withNoHistoryEverythingSaysThereIsNothingYet() = runTest(dispatcher) {
        val vm = create()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.hasAnyPractice)
        assertEquals(4, state.weeks.size)
        assertEquals(0, state.outcomes.started)
        assertEquals(NotEnoughEvidence.NO_REPEATED_EXERCISE, (state.fourWeek as FourWeekResult.Insufficient).reason)
        assertNull(state.weaknessesResolved)
    }

    @Test
    fun repeatedAttemptsOverWeeksGiveAMeasuredChangeAndPracticeDays() = runTest(dispatcher) {
        attempt("r1", "explain_60s", 27, fillers = 9.0)
        attempt("r2", "explain_60s", 20, fillers = 8.0)
        attempt("r3", "explain_60s", 8, fillers = 4.0)
        attempt("r4", "explain_60s", 2, fillers = 3.0)
        val vm = create()
        advanceUntilIdle()

        val state = vm.uiState.value
        val measured = state.fourWeek as FourWeekResult.Measured
        assertEquals(4, measured.attempts)
        assertTrue(state.hasAnyPractice)
        assertEquals(4, state.weeks.sumOf { it.practiceDays })
        assertEquals("Explain a concept in 60 seconds", state.measuredExerciseTitle)
    }

    @Test
    fun startedAndFinishedSuggestionsAreCounted() = runTest(dispatcher) {
        val drill = com.assistant.domain.practice.PracticeActivityCatalog.ALL.first { it.id == "drill:no_fillers" }
        attempt("r1", drill.exerciseId!!, 1)
        val startedAt = now - 1 * day - 60_000
        choices.record(RecommendationChoice("s1", drill.id, ChoiceKind.STARTED, startedAt))
        choices.record(RecommendationChoice("s2", "drill:star_story", ChoiceKind.STARTED, now - 5 * day))
        val vm = create()
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.outcomes.started)
        assertEquals(1, vm.uiState.value.outcomes.finished)
    }
}
