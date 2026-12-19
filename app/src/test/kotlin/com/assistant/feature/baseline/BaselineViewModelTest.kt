package com.assistant.feature.baseline

import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.AcousticMetrics
import com.assistant.domain.speech.metrics.FluencyMetrics
import com.assistant.domain.speech.metrics.LoudnessMetrics
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.PaceMetrics
import com.assistant.domain.speech.metrics.PauseMetrics
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BaselineViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeLearningRepository : LearningRepository {
        val skillsState = MutableStateFlow<List<Skill>>(emptyList())
        val observations = mutableListOf<SkillObservation>()
        val memoryItemsState = MutableStateFlow<List<MemoryItem>>(emptyList())
        val attemptsState = MutableStateFlow<List<ExerciseAttempt>>(emptyList())

        override fun getSkillsFlow(): Flow<List<Skill>> = skillsState.asStateFlow()
        override fun getSkill(id: String): Flow<Skill?> = MutableStateFlow(null)
        override suspend fun saveSkill(skill: Skill) {}
        override suspend fun recordObservations(obs: List<SkillObservation>) {
            observations.addAll(obs)
        }
        override suspend fun getObservationsForSkill(skillId: String): List<SkillObservation> =
            observations.filter { it.skillId == skillId }
        override suspend fun getAllObservations(): List<SkillObservation> = observations

        override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = memoryItemsState.asStateFlow()
        override suspend fun getConfirmedMemoryItems(): List<MemoryItem> =
            memoryItemsState.value.filter { it.status == MemoryItemStatus.CONFIRMED }
        override suspend fun saveMemoryItem(item: MemoryItem): String = item.id
        override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {}
        override suspend fun deleteMemoryItem(id: String) {}
        override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) {}
        override suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence> = emptyList()

        override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = MutableStateFlow(emptyList())
        override suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard> = emptyList()
        override suspend fun saveReviewCard(card: ReviewCard) {}
        override suspend fun deleteReviewCard(id: String) {}

        override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = attemptsState.asStateFlow()
        override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) {
            attemptsState.value = attemptsState.value + attempt
        }
        override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = attemptsState.value

        override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) {}
        override suspend fun dismissSkill(skillId: String, nowMs: Long) = Unit
        override suspend fun restoreSkill(skillId: String) = Unit
        override suspend fun clearAll() {}
    }

    private val recordings = object : RecordingRepository {
        override suspend fun saveRecording(recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?): String = error("unused")
        override suspend fun getRecording(id: String): RecordingItem? = null
        override fun observeAllRecordings(): Flow<List<RecordingItem>> = flowOf(emptyList())
        override suspend fun getAllRecordings() = emptyList<RecordingItem>()
        override suspend fun getTranscriptWords(recordingId: String) = emptyList<AsrWord>()
        override suspend fun getSpeechReport(recordingId: String): SpeechReport? = null
        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = flowOf(null)
        override suspend fun deleteRecording(id: String) = Unit
        override suspend fun deleteAllRecordings() = Unit
        override suspend fun enforceRetentionPolicy(currentTimeMs: Long) = 0
    }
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

    private val learning = FakeLearningRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun attempt(index: Int, taskId: String, at: Long) =
        ExerciseAttempt("a$index", taskId, PracticeSessions.sessionIdFor("rec$index"), at)

    private fun viewModel(now: Long = 2_000L) =
        BaselineViewModel(learning, LoadBaselineUseCase(recordings, evaluations)).also { it.clock = { now } }

    @Test
    fun aiWeaknessesTheLanguageProfileRelatesToAreTaggedOnlyWhenTheLensIsOn() = runTest(dispatcher) {
        val profiles = com.assistant.testing.FakeProfileRepository(com.assistant.testing.userProfileWithNativeLanguage("te"))
        val vm = BaselineViewModel(
            learning, LoadBaselineUseCase(recordings, evaluations), profiles, com.assistant.testing.FakeLanguageProfileRepository()
        )
        advanceUntilIdle()
        assertEquals(NativeLanguageHint("Telugu", setOf("grammar")), vm.uiState.value.nativeLanguageHint)

        profiles.profile.value = com.assistant.testing.userProfileWithNativeLanguage("other")
        advanceUntilIdle()
        assertEquals(null, vm.uiState.value.nativeLanguageHint)
    }

    @Test
    fun withNothingRecordedAllFiveTasksAreToDoAndThereAreNoResults() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(5, state.tasks.size)
        assertTrue(state.tasks.none { it.done })
        assertEquals(null, state.report)
    }

    @Test
    fun recordedTasksAreShownAndNothingIsRankedUntilAllFiveAreDone() = runTest(dispatcher) {
        learning.attemptsState.value = BaselineTasks.ALL.take(4).mapIndexed { i, t -> attempt(i, t.id, 1000L + i) }
        val vm = viewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(4, state.progress.doneCount)
        assertEquals(null, state.report)
        assertFalse(state.tasks.last().done)
    }

    @Test
    fun aFinishedRoundGivesAReportAndTheRepeatIsDueAfterFourWeeks() = runTest(dispatcher) {
        learning.attemptsState.value = BaselineTasks.ALL.mapIndexed { i, t -> attempt(i, t.id, 1000L + i) }
        val soon = viewModel(now = 2_000L)
        advanceUntilIdle()
        assertTrue(soon.uiState.value.report != null)
        assertFalse(soon.uiState.value.isRepeatDue)

        val later = viewModel(now = 1004L + 29L * 24 * 60 * 60 * 1000)
        advanceUntilIdle()
        assertTrue(later.uiState.value.isRepeatDue)
    }

    @Test
    fun aNewAttemptUpdatesTheScreenWithoutReopeningIt() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        learning.recordExerciseAttempt(attempt(0, BaselineTasks.ALL[0].id, 1000L))
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.progress.doneCount)
        assertTrue(vm.uiState.value.tasks[0].done)
    }

    @Test
    fun aRoundUnderWayShowsEarlyMeasurementsAndTheTimeLeft() = runTest(dispatcher) {
        val stored = com.assistant.testing.FakeRecordingRepository()
        BaselineTasks.ALL.take(2).forEachIndexed { i, _ ->
            stored.saveRecording(
                RecordingItem(id = "rec$i", filePath = "", durationMs = 60_000L, createdAt = 1_000L + i),
                listOf(AsrWord("hello", 0, 100)), com.assistant.testing.speechReport(fillers = 4.0, wpm = 150.0), "asr",
                PracticeSessions.sessionIdFor("rec$i")
            )
        }
        learning.attemptsState.value = BaselineTasks.ALL.take(2).mapIndexed { i, t -> attempt(i, t.id, 1000L + i) }
        val vm = BaselineViewModel(learning, LoadBaselineUseCase(stored, evaluations)).also { it.clock = { 2_000L } }
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(null, state.report)
        assertEquals(2, state.early?.tasksMeasured)
        assertEquals(150.0, state.early!!.medianWpm, 0.001)
        assertEquals(9, state.progress.minutesLeft)
    }
}
