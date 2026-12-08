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
        assertEquals(MeasuredMetric.PACE, state.measuredPaceTrend!!.metric)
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

    @Test
    fun testDashboardShowsTheSamePracticeStatsAsHome() = runTest(testDispatcher) {
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        fun at(day: Int, hour: Int, minute: Int = 0) =
            java.time.LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
        // Drills yesterday and today (60 s each), and a 20-minute interview yesterday.
        learningRepository.attemptsState.value = listOf(
            ExerciseAttempt("a1", "explain_60s", completedAt = at(9, 9)),
            ExerciseAttempt("a2", "explain_60s", completedAt = at(10, 9))
        )
        val interview = com.assistant.domain.session.Session(
            "i1", com.assistant.domain.session.SessionType.INTERVIEW, "technical",
            startedAt = at(9, 10), endedAt = at(9, 10, 20)
        )
        val sessions = object : com.assistant.domain.session.SessionRepository {
            override fun getAllSessions() = kotlinx.coroutines.flow.flowOf(listOf(interview))
            override fun getTurnsForSession(sessionId: String) =
                kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.session.Turn>())
            override suspend fun getSession(id: String) = interview.takeIf { it.id == id }
            override suspend fun getTurn(id: String): com.assistant.domain.session.Turn? = null
            override suspend fun saveSession(session: com.assistant.domain.session.Session) = Unit
            override suspend fun saveTurn(turn: com.assistant.domain.session.Turn) = Unit
            override suspend fun deleteTurn(id: String) = Unit
            override suspend fun deleteSession(id: String) = Unit
            override suspend fun clearAll() = Unit
        }

        viewModel = ProgressViewModel(recordingRepository, learningRepository, sessions).apply {
            clock = { at(10, 18) }
            this.zone = zone
        }
        advanceUntilIdle()

        val stats = viewModel.uiState.value.practiceStats
        assertEquals(
            com.assistant.domain.learning.PracticeStatsCalculator.stats(
                listOf(interview), learningRepository.attemptsState.value, at(10, 18), zone
            ),
            stats
        )
        assertEquals(2, stats.dayStreak)
        assertEquals(20 + 2, stats.estimatedPracticeMinutes)
        assertEquals(3, stats.sessionsThisWeek)
    }

    // --- M11 Task 4: tabs, overview, changes ---

    @Test
    fun testEmptyStateShowsOverviewWithNothingMeasured() = runTest(testDispatcher) {
        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ProgressTab.OVERVIEW, state.selectedTab)
        assertEquals(com.assistant.domain.learning.CombinedProgress.Hidden, state.overview!!.combined)
        assertNull(state.overview!!.communication.level)
        assertNull(state.changes!!.combined)
        assertTrue(state.recentImprovements.isEmpty())
    }

    @Test
    fun testProvisionalSkillsGiveNoLevelAndNoChange() = runTest(testDispatcher) {
        learningRepository.skillsState.value = listOf(
            Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = null, isProvisional = true,
                observationCount = 1, sessionCount = 1)
        )
        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.overview!!.communication.level)
        assertEquals(1, state.overview!!.communication.provisionalSkills)
        assertEquals(com.assistant.domain.learning.CombinedProgress.Hidden, state.overview!!.combined)
    }

    @Test
    fun testFullStateSplitsWeaknessesByTrackAndListsImprovingSkills() = runTest(testDispatcher) {
        learningRepository.skillsState.value = listOf(
            Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = 3.0, isProvisional = false,
                observationCount = 6, sessionCount = 3, trend = SkillTrend.IMPROVING),
            Skill("depth", SkillCategory.INTERVIEW_CONTENT, "Depth", level = 2.0, isProvisional = false,
                observationCount = 4, sessionCount = 2)
        )
        learningRepository.memoryItemsState.value = listOf(
            MemoryItem("m1", MemoryItemType.RECURRING_MISTAKE, MemoryItemStatus.CONFIRMED, "Watch clarity", "clarity", 1, 1),
            MemoryItem("m2", MemoryItemType.RECURRING_MISTAKE, MemoryItemStatus.CONFIRMED, "Watch depth", "depth", 1, 1)
        )
        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        val combined = state.overview!!.combined as com.assistant.domain.learning.CombinedProgress.Shown
        assertEquals(2.5, combined.level, 0.001) // 50/50 default split of 3.0 and 2.0
        assertEquals(listOf("m1"), state.communicationMistakes.map { it.id })
        assertEquals(listOf("m2"), state.interviewMistakes.map { it.id })
        assertEquals(listOf("clarity"), state.recentImprovements.map { it.id })
    }

    @Test
    fun testSelectingATabKeepsItAcrossRecomputes() = runTest(testDispatcher) {
        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()
        viewModel.selectTab(ProgressTab.INTERVIEW)
        learningRepository.attemptsState.value = listOf(ExerciseAttempt("a", "explain_60s", completedAt = 1))
        advanceUntilIdle()
        assertEquals(ProgressTab.INTERVIEW, viewModel.uiState.value.selectedTab)
    }

    // --- M11 Task 5: track screen ---

    @Test
    fun testTrackTabIsIndependentOfTheDashboardTabAndSurvivesRecomputes() = runTest(testDispatcher) {
        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()
        viewModel.selectTab(ProgressTab.COMMUNICATION)
        viewModel.selectTrackTab(TrackTab.SKILLS)
        learningRepository.attemptsState.value = listOf(ExerciseAttempt("a", "explain_60s", completedAt = 1))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(TrackTab.SKILLS, state.selectedTrackTab)
        assertEquals(ProgressTab.COMMUNICATION, state.selectedTab)
    }

    @Test
    fun testSkillChangesComeThroughForTheSkillsTab() = runTest(testDispatcher) {
        val day = 24 * 60 * 60 * 1000L
        val now = 100 * day
        fun o(session: String, score: Double, daysAgo: Int, n: Int = 0) =
            SkillObservation("$session-$daysAgo-$n", "clarity", session, score, now - daysAgo * day + n, "q")
        val observations = listOf(
            o("s1", 2.0, 10), o("s2", 2.0, 10, 1), o("s2", 2.0, 9),
            o("s3", 4.0, 3), o("s4", 4.0, 2), o("s4", 4.0, 1)
        )
        learningRepository.observations.addAll(observations)
        learningRepository.skillsState.value = listOf(
            com.assistant.domain.learning.LearningEngine.computeSkillStatus("clarity", SkillCategory.COMMUNICATION, "Clarity", observations)
        )
        viewModel = ProgressViewModel(recordingRepository, learningRepository).apply { clock = { now } }
        advanceUntilIdle()

        val change = viewModel.uiState.value.changes!!.bySkill["clarity"]
        assertNotNull(change)
        assertTrue(change!! >= com.assistant.domain.learning.ProgressChange.MIN_CHANGE)
    }

    // --- P2.4 Task 10: Insights ---

    @Test
    fun testInsightsShowARecentSlipLabelledAsAiOpinionData() = runTest(testDispatcher) {
        learningRepository.skillsState.value = listOf(
            Skill(id = "clarity", category = SkillCategory.COMMUNICATION, name = "Clarity", level = 3.0,
                observationCount = 6, sessionCount = 6, trend = SkillTrend.REGRESSING, isProvisional = false)
        )
        listOf(4.0, 4.0, 4.0, 2.0, 2.0, 2.0).forEachIndexed { i, score ->
            learningRepository.observations += SkillObservation("o$i", "clarity", "s$i", score, timestamp = i.toLong(), evidence = "")
        }
        val noSessions = object : com.assistant.domain.session.SessionRepository {
            override fun getAllSessions() = kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.session.Session>())
            override fun getTurnsForSession(sessionId: String) =
                kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.session.Turn>())
            override suspend fun getSession(id: String): com.assistant.domain.session.Session? = null
            override suspend fun getTurn(id: String): com.assistant.domain.session.Turn? = null
            override suspend fun saveSession(session: com.assistant.domain.session.Session) = Unit
            override suspend fun saveTurn(turn: com.assistant.domain.session.Turn) = Unit
            override suspend fun deleteTurn(id: String) = Unit
            override suspend fun deleteSession(id: String) = Unit
            override suspend fun clearAll() = Unit
        }
        val noAssessments = object : com.assistant.domain.evaluation.EvaluationRepository {
            override suspend fun saveAssessment(record: com.assistant.domain.evaluation.AssessmentRecord, recordingId: String?, sessionId: String?) =
                com.assistant.domain.common.DomainResult.Success(Unit)
            override suspend fun getAssessment(id: String): com.assistant.domain.evaluation.AssessmentRecord? = null
            override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<com.assistant.domain.evaluation.AssessmentRecord>()
            override fun observeAssessmentsForRecording(recordingId: String) =
                kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.evaluation.AssessmentRecord>())
            override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<com.assistant.domain.evaluation.AssessmentRecord>()
            override fun observeAssessmentsForTurn(turnId: String) =
                kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.evaluation.AssessmentRecord>())
            override suspend fun deleteAssessment(id: String) = com.assistant.domain.common.DomainResult.Success(Unit)
        }
        val insights = com.assistant.domain.learning.adaptive.LearningInsightsUseCase(
            learningRepository, noSessions, noAssessments, recordingRepository,
            com.assistant.domain.learning.SkillIntake(learningRepository)
        )

        viewModel = ProgressViewModel(recordingRepository, learningRepository, noSessions, null, insights)
        advanceUntilIdle()

        val loaded = viewModel.uiState.value.insights
        assertNotNull(loaded)
        assertEquals(listOf("clarity"), loaded!!.slips.aiJudged.map { it.skillId })
        assertTrue(loaded.slips.measured.isEmpty())
    }

    @Test
    fun testWithoutInsightsTheSectionHasNothingToShow() = runTest(testDispatcher) {
        viewModel = ProgressViewModel(recordingRepository, learningRepository)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.insights)
    }
}
