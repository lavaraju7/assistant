package com.assistant.feature.progress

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

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeRecordingRepository : RecordingRepository {
        val speechReports = mutableListOf<SpeechReport>()

        override suspend fun saveRecording(
            recording: RecordingItem,
            words: List<AsrWord>,
            report: SpeechReport,
            asrModelId: String,
            sessionId: String?
        ): String = recording.id

        override suspend fun getRecording(id: String): RecordingItem? = null
        override fun observeAllRecordings(): Flow<List<RecordingItem>> = MutableStateFlow(emptyList())
        override suspend fun getAllRecordings(): List<RecordingItem> = emptyList()
        override suspend fun getTranscriptWords(recordingId: String): List<AsrWord> = emptyList()
        override suspend fun getSpeechReport(recordingId: String): SpeechReport? =
            speechReports.find { it.hashCode().toString() == recordingId }
        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = MutableStateFlow(null)
        override suspend fun deleteRecording(id: String) {}
        override suspend fun deleteAllRecordings() {}
        override suspend fun enforceRetentionPolicy(currentTimeMs: Long): Int = 0

        override suspend fun getAllSpeechReports(): List<SpeechReport> = speechReports
    }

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
        override suspend fun clearAll() {}
    }

    private lateinit var recordingRepository: FakeRecordingRepository
    private lateinit var learningRepository: FakeLearningRepository
    private lateinit var viewModel: ProgressViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        recordingRepository = FakeRecordingRepository()
        learningRepository = FakeLearningRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testMeasuredSpeechTrendsPopulatedAndSeparatedFromAi() = runTest {
        // Create 6 speech reports (>= 5 triggers baseline calculation)
        val wpmValues = listOf(120.0, 130.0, 135.0, 140.0, 150.0, 155.0)
        for (i in wpmValues.indices) {
            val pace = PaceMetrics(
                totalDurationSec = 60.0,
                speechDurationSec = 50.0,
                wordCountExcludingFillers = 100,
                overallWpm = wpmValues[i],
                articulationWpm = wpmValues[i],
                windowedRates = emptyList(),
                paceConsistencyCv = 0.1,
                minWindowWpm = wpmValues[i],
                maxWindowWpm = wpmValues[i],
                stdDevWindowWpm = 5.0
            )
            val pauses = PauseMetrics(
                count = 8,
                meanDurationMs = 500.0,
                maxDurationMs = 1200L,
                pausesPerMinute = 8.0,
                pauseRatio = 0.15,
                betweenSentenceCount = 5,
                withinSentenceCount = 3,
                extendedSilenceCount = 0,
                pauses = emptyList()
            )
            val fluency = FluencyMetrics(
                fillersCount = 3,
                possibleFillersCount = 0,
                repetitionsCount = 0,
                restartsCount = 0,
                fillersPerMinute = 3.0,
                fillersPer100Words = 3.0 - (i * 0.3),
                items = emptyList()
            )
            val acoustics = AcousticMetrics(
                pitch = null,
                loudness = LoudnessMetrics(-20.0, 3.0, -35.0, -12.0),
                rhythmMeanDurationMs = 200.0,
                rhythmDurationCv = 0.2,
                sentenceIntonations = emptyList()
            )

            val report = SpeechReport(
                pace = Measured(pace, com.assistant.domain.speech.metrics.MetricConfidence.HIGH),
                pauses = Measured(pauses, com.assistant.domain.speech.metrics.MetricConfidence.HIGH),
                fluency = Measured(fluency, com.assistant.domain.speech.metrics.MetricConfidence.HIGH),
                acoustics = Measured(acoustics, com.assistant.domain.speech.metrics.MetricConfidence.HIGH),
                observations = emptyList(),
                positives = emptyList(),
                improvementAreas = emptyList()
            )
            recordingRepository.speechReports.add(report)
        }

        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)

        // Measured pace trend
        assertNotNull(state.measuredPaceTrend)
        assertEquals("Speech Pace", state.measuredPaceTrend!!.title)
        assertEquals(6, state.measuredPaceTrend!!.points.size)
        // Baseline should exist since >= 5 values
        assertNotNull(state.measuredPaceTrend!!.currentBaseline)
        assertTrue(state.measuredPaceTrend!!.currentBaseline!!.median > 0.0)

        // Period comparison
        assertNotNull(state.measuredPaceTrend!!.comparison)
        assertTrue(state.measuredPaceTrend!!.comparison!!.thisPeriodAvg > state.measuredPaceTrend!!.comparison!!.previousPeriodAvg)

        // Measured pause & filler trends
        assertNotNull(state.measuredPauseTrend)
        assertNotNull(state.measuredFillerTrend)
        assertTrue(state.measuredFillerTrend!!.comparison!!.isImproving) // filler rate reduced
    }

    @Test
    fun testAiSkillsSeparatedAndLabeledWithProvisionalPill() = runTest {
        // Skill 1: Provisional (less than 3 observations across 2 sessions)
        val provisionalSkill = Skill(
            id = "clarity",
            category = SkillCategory.COMMUNICATION,
            name = "Clarity",
            level = null,
            spread = 0.0,
            observationCount = 1,
            sessionCount = 1,
            isProvisional = true,
            trend = SkillTrend.INSUFFICIENT_DATA
        )

        // Skill 2: Established non-provisional skill
        val establishedSkill = Skill(
            id = "conciseness",
            category = SkillCategory.COMMUNICATION,
            name = "Conciseness",
            level = 4.2,
            spread = 0.25,
            observationCount = 5,
            sessionCount = 3,
            isProvisional = false,
            trend = SkillTrend.IMPROVING
        )

        learningRepository.skillsState.value = listOf(provisionalSkill, establishedSkill)
        learningRepository.observations.addAll(
            listOf(
                SkillObservation("o1", "clarity", "s1", 3.0, 1000L, "ev1"),
                SkillObservation("o2", "conciseness", "s1", 4.0, 1000L, "ev2"),
                SkillObservation("o3", "conciseness", "s2", 4.5, 2000L, "ev3")
            )
        )

        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.communicationSkills.size)

        val clarityHistory = state.communicationSkills.find { it.skill.id == "clarity" }
        assertNotNull(clarityHistory)
        assertTrue(clarityHistory!!.skill.isProvisional)
        assertNull(clarityHistory.skill.level) // Null level per Hard Rule 6

        val concisenessHistory = state.communicationSkills.find { it.skill.id == "conciseness" }
        assertNotNull(concisenessHistory)
        assertFalse(concisenessHistory!!.skill.isProvisional)
        assertEquals(4.2, concisenessHistory.skill.level!!, 0.01)
        assertEquals(2, concisenessHistory.points.size)
    }

    @Test
    fun testRecurringWeaknessesPopulated() = runTest {
        val mistake1 = MemoryItem(
            id = "m1",
            type = MemoryItemType.RECURRING_MISTAKE,
            status = MemoryItemStatus.CONFIRMED,
            content = "Repeatedly says 'um' before answering technical questions",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        val rejectedMistake = MemoryItem(
            id = "m2",
            type = MemoryItemType.RECURRING_MISTAKE,
            status = MemoryItemStatus.REJECTED,
            content = "Talks too fast",
            createdAt = 1000L,
            updatedAt = 1000L
        )

        learningRepository.memoryItemsState.value = listOf(mistake1, rejectedMistake)

        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.recurringMistakes.size)
        assertEquals("m1", state.recurringMistakes[0].id)
    }

    @Test
    fun testExerciseCompletionStatsPopulated() = runTest {
        learningRepository.attemptsState.value = listOf(
            ExerciseAttempt("att-1", "two_minute_elevator_pitch", null, 1000L, null, null),
            ExerciseAttempt("att-2", "two_minute_elevator_pitch", null, 2000L, null, null),
            ExerciseAttempt("att-3", "technical_explanation", null, 3000L, null, null)
        )

        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(3, state.totalExercisesCompleted)
        assertEquals(2, state.thisPeriodExercisesCount)
        assertEquals(1, state.previousPeriodExercisesCount)
    }
}
