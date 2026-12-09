package com.assistant.feature.interview

import com.assistant.R
import com.assistant.ui.UiText
import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.interview.InterviewEngine
import com.assistant.domain.interview.InterviewQuestionGenerator
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Token
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionType
import com.assistant.domain.session.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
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
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class InterviewReportViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLlmEngine : LlmEngine {
        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()
        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult = LoadResult.Success(model.id)
        override fun generate(request: GenerationRequest): Flow<Token> = flow { emit(Token("{}", 0)) }
        override suspend fun unload() { _state.value = EngineState.Unloaded }
    }

    private class FakeModelRepository : ModelRepository {
        val model = InstalledModel(
            id = "chat-model-01",
            role = ModelRole.CHAT,
            runtime = "llama.cpp",
            displayName = "Chat Model",
            fileName = "model.gguf",
            path = "/dummy",
            sizeBytes = 1000L,
            sha256 = "dummy",
            status = ModelStatus.INSTALLED,
            license = "MIT"
        )
        override fun getInstalledModels(): Flow<List<InstalledModel>> = flowOf(listOf(model))
        override suspend fun getInstalledModel(id: String): InstalledModel? = model
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> = listOf(model)
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }

    private class FakeSessionRepository : SessionRepository {
        val sessions = mutableMapOf<String, Session>()
        override fun getAllSessions(): Flow<List<Session>> = flowOf(sessions.values.toList())
        override fun getTurnsForSession(sessionId: String): Flow<List<Turn>> = flowOf(emptyList())
        override suspend fun getSession(id: String): Session? = sessions[id]
        override suspend fun getTurn(id: String): Turn? = null
        override suspend fun saveSession(session: Session) { sessions[session.id] = session }
        override suspend fun saveTurn(turn: Turn) {}
        override suspend fun deleteTurn(id: String) {}
        override suspend fun deleteSession(id: String) { sessions.remove(id) }
        override suspend fun clearAll() { sessions.clear() }
    }

    private class FakeEvaluationRepository : EvaluationRepository {
        val assessments = mutableListOf<AssessmentRecord>()
        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> {
            assessments.add(record)
            return DomainResult.Success(Unit)
        }
        override suspend fun getAssessment(id: String): AssessmentRecord? = assessments.find { it.id == id }
        override suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord> = assessments
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(assessments)
        override suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord> = assessments.filter { it.turnId == turnId }
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(assessments)
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class FakeLearningRepository : LearningRepository {
        var lastFeedback: Pair<String, EvidenceQuality>? = null
        override fun getSkillsFlow(): Flow<List<Skill>> = flowOf(emptyList())
        override fun getSkill(id: String): Flow<Skill?> = flowOf(null)
        override suspend fun saveSkill(skill: Skill) {}
        override suspend fun recordObservations(observations: List<SkillObservation>) {}
        override suspend fun getObservationsForSkill(skillId: String): List<SkillObservation> = emptyList()
        override suspend fun getAllObservations(): List<SkillObservation> = emptyList()
        override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = flowOf(emptyList())
        override suspend fun getConfirmedMemoryItems(): List<MemoryItem> = emptyList()
        override suspend fun saveMemoryItem(item: MemoryItem): String = item.id
        override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {}
        override suspend fun deleteMemoryItem(id: String) {}
        override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) {}
        override suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence> = emptyList()
        override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = flowOf(emptyList())
        override suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard> = emptyList()
        override suspend fun saveReviewCard(card: ReviewCard) {}
        override suspend fun deleteReviewCard(id: String) {}
        override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = flowOf(emptyList())
        override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) {}
        override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = emptyList()
        override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) {
            lastFeedback = Pair(assessmentId, quality)
        }
        override suspend fun clearAll() {}
    }

    private lateinit var fakeSessionRepo: FakeSessionRepository
    private lateinit var fakeEvaluationRepo: FakeEvaluationRepository
    private lateinit var fakeLearningRepo: FakeLearningRepository
    private lateinit var interviewEngine: InterviewEngine

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeSessionRepo = FakeSessionRepository()
        fakeEvaluationRepo = FakeEvaluationRepository()
        fakeLearningRepo = FakeLearningRepository()
        interviewEngine = InterviewEngine(
            sessionRepository = fakeSessionRepo,
            modelRepository = FakeModelRepository(),
            generator = InterviewQuestionGenerator(FakeLlmEngine())
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testBlankSessionIdShowsError() = runTest(testDispatcher) {
        val handle = SavedStateHandle(mapOf("sessionId" to ""))
        val viewModel = InterviewReportViewModel(
            savedStateHandle = handle,
            interviewEngine = interviewEngine,
            evaluationRepository = fakeEvaluationRepo,
            learningRepository = fakeLearningRepo
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(UiText.of(R.string.interview_report_error_no_session), state.errorMessage)
    }

    @Test
    fun testSessionNotFoundShowsError() = runTest(testDispatcher) {
        val handle = SavedStateHandle(mapOf("sessionId" to "non_existent_session"))
        val viewModel = InterviewReportViewModel(
            savedStateHandle = handle,
            interviewEngine = interviewEngine,
            evaluationRepository = fakeEvaluationRepo,
            learningRepository = fakeLearningRepo
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(UiText.Plain("Interview session not found"), state.errorMessage)
    }

    @Test
    fun testSuccessfulReportLoadingAndFeedback() = runTest(testDispatcher) {
        val stateJson = """
            {
              "mode": "TECHNICAL",
              "topic": "Distributed Systems",
              "packId": "pack_dist_sys",
              "packVersion": "1.0.0",
              "challengeModeEnabled": false,
              "useLibrary": false,
              "targetQuestionCount": 2,
              "difficulty": "MEDIUM",
              "askedQuestionSummaries": [],
              "questions": [
                {
                  "index": 1,
                  "questionText": "Explain CAP theorem.",
                  "originalQuestionText": "Explain CAP theorem.",
                  "questionTurnId": "turn_q1",
                  "followUpCount": 0,
                  "challengeUsed": false,
                  "answerTurnIds": [],
                  "answerTexts": []
                },
                {
                  "index": 2,
                  "questionText": "How does Raft handle leader election?",
                  "originalQuestionText": "How does Raft handle leader election?",
                  "questionTurnId": "turn_q2",
                  "followUpCount": 0,
                  "challengeUsed": false,
                  "answerTurnIds": [],
                  "answerTexts": []
                }
              ],
              "phase": "COMPLETED",
              "consecutiveHighBands": 0,
              "consecutiveLowBands": 0
            }
        """.trimIndent()

        val session = Session(
            id = "sess_001",
            type = SessionType.INTERVIEW,
            mode = "TECHNICAL",
            stateJson = stateJson
        )
        fakeSessionRepo.saveSession(session)

        // Assessments for Q1
        val q1Content = AssessmentRecord(
            id = "assess_q1_content",
            turnId = "turn_q1",
            kind = AssessmentKind.CONTENT,
            rubricId = "rubric-content",
            rubricVersion = "1.0",
            packId = "pack_dist_sys",
            packVersion = "1.0.0",
            promptVersion = "1.0",
            modelId = "chat-model-01",
            samplingParameters = "{}",
            evidence = listOf("Consistent and partition tolerant"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(DimensionScore("correctness", 4, listOf("evidence"), "Good")),
                strengths = emptyList(),
                problems = emptyList(),
                exerciseId = "ex-dist-01",
                notAssessable = emptyList()
            ),
            createdAtMs = 1000L
        )
        val q1Comm = AssessmentRecord(
            id = "assess_q1_comm",
            turnId = "turn_q1",
            kind = AssessmentKind.COMMUNICATION,
            rubricId = "rubric-comm",
            rubricVersion = "1.0",
            packId = "pack_dist_sys",
            packVersion = "1.0.0",
            promptVersion = "1.0",
            modelId = "chat-model-01",
            samplingParameters = "{}",
            evidence = listOf("Clear structure"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(DimensionScore("clarity", 5, listOf("evidence"), "Clear")),
                strengths = emptyList(),
                problems = emptyList(),
                exerciseId = "ex-comm-01",
                notAssessable = emptyList()
            ),
            createdAtMs = 1000L
        )

        // Assessments for Q2
        val q2Content = AssessmentRecord(
            id = "assess_q2_content",
            turnId = "turn_q2",
            kind = AssessmentKind.CONTENT,
            rubricId = "rubric-content",
            rubricVersion = "1.0",
            packId = "pack_dist_sys",
            packVersion = "1.0.0",
            promptVersion = "1.0",
            modelId = "chat-model-01",
            samplingParameters = "{}",
            evidence = listOf("Term numbers"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(DimensionScore("correctness", 2, listOf("evidence"), "Needs depth")),
                strengths = emptyList(),
                problems = emptyList(),
                exerciseId = "ex-dist-02",
                notAssessable = emptyList()
            ),
            createdAtMs = 1000L
        )
        val q2Comm = AssessmentRecord(
            id = "assess_q2_comm",
            turnId = "turn_q2",
            kind = AssessmentKind.COMMUNICATION,
            rubricId = "rubric-comm",
            rubricVersion = "1.0",
            packId = "pack_dist_sys",
            packVersion = "1.0.0",
            promptVersion = "1.0",
            modelId = "chat-model-01",
            samplingParameters = "{}",
            evidence = listOf("A bit rambling"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(DimensionScore("clarity", 3, listOf("evidence"), "Rambling")),
                strengths = emptyList(),
                problems = emptyList(),
                exerciseId = "ex-comm-02",
                notAssessable = emptyList()
            ),
            createdAtMs = 1000L
        )

        fakeEvaluationRepo.assessments.addAll(listOf(q1Content, q1Comm, q2Content, q2Comm))

        val handle = SavedStateHandle(mapOf("sessionId" to "sess_001"))
        val viewModel = InterviewReportViewModel(
            savedStateHandle = handle,
            interviewEngine = interviewEngine,
            evaluationRepository = fakeEvaluationRepo,
            learningRepository = fakeLearningRepo
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(InterviewMode.TECHNICAL, state.mode)
        assertEquals("Distributed Systems", state.topic)
        assertEquals(2, state.questionReports.size)

        // Q1 checks
        val r1 = state.questionReports[0]
        assertEquals(1, r1.index)
        assertEquals("Explain CAP theorem.", r1.questionText)
        assertEquals("assess_q1_content", r1.contentAssessment?.id)
        assertEquals("assess_q1_comm", r1.communicationAssessment?.id)

        // Q2 checks
        val r2 = state.questionReports[1]
        assertEquals(2, r2.index)
        assertEquals("How does Raft handle leader election?", r2.questionText)
        assertEquals("assess_q2_content", r2.contentAssessment?.id)
        assertEquals("assess_q2_comm", r2.communicationAssessment?.id)

        // Averages: Content (4 and 2 -> 3.0), Communication (5 and 3 -> 4.0)
        assertEquals(3.0, state.averageContentBand!!, 0.001)
        assertEquals(4.0, state.averageCommunicationBand!!, 0.001)

        // Submit feedback for assess_q1_content
        viewModel.submitFeedback("assess_q1_content", EvidenceQuality.POSITIVE)
        advanceUntilIdle()

        assertEquals(EvidenceQuality.POSITIVE, viewModel.uiState.value.feedbackByAssessmentId["assess_q1_content"])
        assertEquals(Pair("assess_q1_content", EvidenceQuality.POSITIVE), fakeLearningRepo.lastFeedback)

        // Submit negative feedback for assess_q2_comm
        viewModel.submitFeedback("assess_q2_comm", EvidenceQuality.NEGATIVE)
        advanceUntilIdle()

        assertEquals(EvidenceQuality.NEGATIVE, viewModel.uiState.value.feedbackByAssessmentId["assess_q2_comm"])
        assertEquals(Pair("assess_q2_comm", EvidenceQuality.NEGATIVE), fakeLearningRepo.lastFeedback)
    }

    @Test
    fun testLoopReportGroupsQuestionsByStage() = runTest(testDispatcher) {
        val loop = com.assistant.domain.interview.LoopCatalog.SENIOR_LEAD
        val json = """
            {
              "mode": "BEHAVIOURAL", "topic": "A project", "packId": "pack-senior-engineer-interview", "packVersion": "1.0.0",
              "questions": [
                { "index": 0, "questionText": "Tell me about a project.", "questionTurnId": "t0", "stageIndex": 0 },
                { "index": 1, "questionText": "Design a ledger.", "questionTurnId": "t1", "stageIndex": 1 }
              ],
              "phase": "COMPLETED",
              "stages": [
                { "title": "Project deep-dive", "kind": "DEEP_DIVE", "mode": "BEHAVIOURAL", "topic": "A project", "packId": "pack-senior-engineer-interview", "questionCount": 1 },
                { "title": "System design", "kind": "SYSTEM_DESIGN", "mode": "TECHNICAL", "topic": "A ledger", "packId": "pack-system-design-interview", "questionCount": 1 }
              ],
              "stageIndex": 1,
              "loopId": "loop_senior_lead"
            }
        """.trimIndent()
        fakeSessionRepo.saveSession(Session(id = "loop_1", type = SessionType.INTERVIEW, mode = loop.id, stateJson = json))

        val viewModel = InterviewReportViewModel(
            savedStateHandle = SavedStateHandle(mapOf("sessionId" to "loop_1")),
            interviewEngine = interviewEngine,
            evaluationRepository = fakeEvaluationRepo,
            learningRepository = fakeLearningRepo
        )
        advanceUntilIdle()

        val ui = viewModel.uiState.value
        assertEquals(loop.title, ui.loopTitle)
        assertEquals(listOf(1, 2), ui.questionReports.map { it.stageNumber })
        assertEquals(listOf("Project deep-dive", "System design"), ui.questionReports.map { it.stageTitle })
        assertEquals(null, ui.questionReports.first().speech)
    }
}
