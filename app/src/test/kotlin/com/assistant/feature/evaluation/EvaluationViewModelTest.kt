package com.assistant.feature.evaluation

import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.StrengthItem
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
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.SpeechReport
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
class EvaluationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLlmEngine : LlmEngine {
        var output: String = "{}"
        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()

        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            _state.value = EngineState.Ready(model.id)
            return LoadResult.Success(model.id)
        }

        val requests = mutableListOf<GenerationRequest>()

        override fun generate(request: GenerationRequest): Flow<Token> = flow {
            requests += request
            output.chunked(10).forEachIndexed { idx, chunk ->
                emit(Token(text = chunk, index = idx))
            }
        }

        override suspend fun unload() {
            _state.value = EngineState.Unloaded
        }
    }

    private class FakeCoachingPackRepository : CoachingPackRepository {
        override fun getInstalledPacks(): Flow<List<CoachingPack>> = flowOf(listOf(BuiltInPacks.COMMUNICATION_MASTERY_PACK))
        override suspend fun getPack(id: String, version: String?): CoachingPack? = BuiltInPacks.COMMUNICATION_MASTERY_PACK
        override fun getActivePack(): Flow<CoachingPack?> = flowOf(BuiltInPacks.COMMUNICATION_MASTERY_PACK)
        override suspend fun setActivePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> = DomainResult.Success(BuiltInPacks.COMMUNICATION_MASTERY_PACK)
        override suspend fun deletePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class FakeEvaluationRepository : EvaluationRepository {
        val saved = mutableListOf<AssessmentRecord>()
        val sessionIds = mutableListOf<String?>()

        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> {
            saved.add(record)
            sessionIds.add(sessionId)
            return DomainResult.Success(Unit)
        }

        override suspend fun getAssessment(id: String): AssessmentRecord? = saved.find { it.id == id }
        override suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord> = saved
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(saved)
        override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
        override suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord> = saved
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(saved)
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class FakeModelRepository : ModelRepository {
        val model = InstalledModel(
            id = "test-chat-model",
            role = ModelRole.CHAT,
            runtime = "llama.cpp",
            displayName = "Test Model",
            fileName = "test.gguf",
            path = "/data/models/test.gguf",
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

    private class FakeRecordingRepository : RecordingRepository {
        var recording: RecordingItem? = null
        var words: List<AsrWord> = emptyList()
        var report: SpeechReport? = null

        override suspend fun saveRecording(recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?): String = "rec_001"
        override suspend fun getRecording(id: String): RecordingItem? = recording
        override suspend fun getAllRecordings(): List<RecordingItem> = listOfNotNull(recording)
        override fun observeAllRecordings(): Flow<List<RecordingItem>> = flowOf(listOfNotNull(recording))
        override suspend fun getTranscriptWords(recordingId: String): List<AsrWord> = words
        override suspend fun getSpeechReport(recordingId: String): SpeechReport? = report
        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = flowOf(report)
        override suspend fun deleteRecording(id: String) {}
        override suspend fun deleteAllRecordings() {}
        override suspend fun enforceRetentionPolicy(currentTimeMs: Long): Int = 0
    }

    private lateinit var fakeLlmEngine: FakeLlmEngine
    private lateinit var fakeCoachingPackRepo: FakeCoachingPackRepository
    private lateinit var fakeEvaluationRepo: FakeEvaluationRepository
    private lateinit var fakeModelRepo: FakeModelRepository
    private lateinit var fakeRecordingRepo: FakeRecordingRepository
    private lateinit var useCase: EvaluateCommunicationUseCase

    private val sampleAnswer = "When building our offline first mobile architecture, we encountered severe memory pressure during ASR model loading. To resolve this, we implemented an explicit residency manager that unloads conflicting models."

    private val sampleJson = """
        {
          "dimensions": [
            {
              "key": "logical_structure",
              "band": 4,
              "evidence": ["To resolve this, we implemented an explicit residency manager that unloads conflicting models"],
              "rationale": "Clear progression."
            }
          ],
          "strengths": [
            {
              "point": "Clear architectural context.",
              "evidence": "When building our offline first mobile architecture"
            }
          ],
          "problems": [],
          "improved_example": {
            "original": "When building our offline first mobile architecture",
            "improved": "In our offline mobile architecture"
          },
          "exercise_id": "ex-concise-pitch",
          "not_assessable": ["storytelling", "clarity", "conciseness", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation"]
        }
    """.trimIndent()

    /** [sampleJson] for a chat message: a text answer has no articulation dimension (PLAN.md U2a). */
    private val sampleTextJson = sampleJson.replace(", \"articulation\"", "")

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeLlmEngine = FakeLlmEngine()
        fakeCoachingPackRepo = FakeCoachingPackRepository()
        fakeEvaluationRepo = FakeEvaluationRepository()
        fakeModelRepo = FakeModelRepository()
        fakeRecordingRepo = FakeRecordingRepository()
        // Recordings are evaluated from their stored transcript (S9).
        fakeRecordingRepo.words = sampleAnswer.split(" ").map { AsrWord(it, 0L, 0L) }

        useCase = EvaluateCommunicationUseCase(
            llmEngine = fakeLlmEngine,
            coachingPackRepository = fakeCoachingPackRepo,
            evaluationRepository = fakeEvaluationRepo,
            modelRepository = fakeModelRepo
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testExistingAssessmentLoadedImmediately() = runTest(testDispatcher) {
        val existingRecord = AssessmentRecord(
            id = "assess_existing",
            turnId = "turn_001",
            kind = AssessmentKind.COMMUNICATION,
            rubricId = "rubric-communication-f4",
            rubricVersion = "1.0.0",
            packId = "pack-communication-mastery",
            packVersion = "1.0.0",
            promptVersion = "1.0.0",
            modelId = "qwen2.5-3b-instruct",
            samplingParameters = "{}",
            evidence = listOf("evidence quote"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(DimensionScore("clarity", 4, listOf("evidence quote"), "Clear")),
                exerciseId = "ex-concise-pitch"
            ),
            createdAtMs = 1000L
        )
        fakeEvaluationRepo.saved.add(existingRecord)

        val handle = SavedStateHandle(mapOf("recordingId" to "rec_001"))
        val viewModel = EvaluationViewModel(
            savedStateHandle = handle,
            evaluateCommunicationUseCase = useCase,
            evaluationRepository = fakeEvaluationRepo,
            coachingPackRepository = fakeCoachingPackRepo,
            recordingRepository = fakeRecordingRepo
        )

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.assessment)
        assertEquals("assess_existing", state.assessment?.id)
        assertEquals("ex-concise-pitch", state.recommendedExercise?.id)
    }

    private class FakeSessionRepository(
        private val sessions: List<com.assistant.domain.session.Session> = emptyList(),
        private val turns: List<com.assistant.domain.session.Turn> = emptyList()
    ) : com.assistant.domain.session.SessionRepository {
        override fun getAllSessions() = flowOf(sessions)
        override fun getTurnsForSession(sessionId: String) = flowOf(turns.filter { it.sessionId == sessionId })
        override suspend fun getSession(id: String) = sessions.find { it.id == id }
        override suspend fun getTurn(id: String) = turns.find { it.id == id }
        override suspend fun saveSession(session: com.assistant.domain.session.Session) = Unit
        override suspend fun saveTurn(turn: com.assistant.domain.session.Turn) = Unit
        override suspend fun deleteTurn(id: String) = Unit
        override suspend fun deleteSession(id: String) = Unit
        override suspend fun clearAll() = Unit
    }

    /** A stored chat turn holding [sampleAnswer]; the route carries only its id (S9). */
    private fun answerSessions() = FakeSessionRepository(
        turns = listOf(
            com.assistant.domain.session.Turn(
                id = ANSWER_TURN_ID, sessionId = "chat_session_a", turnIndex = 0,
                role = com.assistant.domain.session.TurnRole.USER, text = sampleAnswer
            )
        )
    )

    @Test
    fun aSavedTextAssessmentIsShownWithoutAnArticulationRating() = runTest(testDispatcher) {
        // Saved before U2a: a chat message rated on articulation as if it had been spoken.
        fakeEvaluationRepo.saved.add(
            AssessmentRecord(
                id = "assess_text",
                turnId = "turn_001",
                kind = AssessmentKind.COMMUNICATION,
                rubricId = "rubric-communication-f4",
                rubricVersion = "1.0.0",
                packId = "pack-communication-mastery",
                packVersion = "1.0.0",
                promptVersion = "1.3.0",
                modelId = "m",
                samplingParameters = "{}",
                evidence = emptyList(),
                confidence = AssessmentConfidence.MEDIUM,
                report = EvaluationReport(
                    dimensions = listOf(DimensionScore("articulation", 2), DimensionScore("clarity", 4))
                ),
                createdAtMs = 1000L,
                answerMode = com.assistant.domain.evaluation.AnswerMode.TEXT
            )
        )

        val viewModel = evaluate(SavedStateHandle(mapOf("turnId" to "turn_001")), answerSessions())
        advanceUntilIdle()

        val shown = viewModel.uiState.value.assessment!!
        assertEquals(com.assistant.domain.evaluation.AnswerMode.TEXT, shown.answerMode)
        assertEquals(listOf("clarity"), shown.report.dimensions.map { it.key })
    }

    private fun savedRecordingAssessment() = AssessmentRecord(
        id = "assess_again", turnId = "turn_x", kind = AssessmentKind.COMMUNICATION,
        rubricId = "rubric-communication-f4", rubricVersion = "1.0.0",
        packId = "pack-communication-mastery", packVersion = "1.0.0", promptVersion = "1.4.0",
        modelId = "m", samplingParameters = "{}", evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(dimensions = listOf(DimensionScore("clarity", 4))),
        createdAtMs = 1000L
    )

    @Test
    fun aPracticeRecordingCanBePractisedAgainOnTheSameExercise() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        val sessions = FakeSessionRepository(
            sessions = listOf(
                com.assistant.domain.practice.PracticeSessions.create("rec_001", "ex-concise-pitch", 0L, 1L)
            )
        )
        val viewModel = evaluate(SavedStateHandle(mapOf("recordingId" to "rec_001")), sessions)
        advanceUntilIdle()
        assertEquals("ex-concise-pitch", viewModel.uiState.value.practiseAgainExerciseId)
    }

    private fun speechReport() = com.assistant.domain.speech.metrics.SpeechReport(
        pace = com.assistant.domain.speech.metrics.Measured(
            com.assistant.domain.speech.metrics.PaceMetrics(60.0, 55.0, 120, 138.0, 148.0, emptyList(), 0.1, 128.0, 148.0, 5.0),
            com.assistant.domain.speech.metrics.MetricConfidence.HIGH
        ),
        pauses = com.assistant.domain.speech.metrics.Measured(
            com.assistant.domain.speech.metrics.PauseMetrics(5, 400.0, 900, 5.0, 0.1, 3, 2, 0, emptyList()),
            com.assistant.domain.speech.metrics.MetricConfidence.HIGH
        ),
        fluency = com.assistant.domain.speech.metrics.Measured(
            com.assistant.domain.speech.metrics.FluencyMetrics(7, 0, 0, 0, 2.0, 2.0, emptyList()),
            com.assistant.domain.speech.metrics.MetricConfidence.HIGH
        ),
        acoustics = com.assistant.domain.speech.metrics.Measured(
            com.assistant.domain.speech.metrics.AcousticMetrics(
                null, com.assistant.domain.speech.metrics.LoudnessMetrics(-20.0, 3.0, -35.0, -12.0), 200.0, 0.3, emptyList()
            ),
            com.assistant.domain.speech.metrics.MetricConfidence.HIGH
        ),
        observations = emptyList(), positives = emptyList(), improvementAreas = emptyList()
    )

    @Test
    fun aRecordingShowsItsMeasuredValuesApartFromTheAiRatings() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        fakeRecordingRepo.report = speechReport()
        val viewModel = evaluate(SavedStateHandle(mapOf("recordingId" to "rec_001")), FakeSessionRepository())
        advanceUntilIdle()
        val measured = viewModel.uiState.value.measured!!
        assertEquals(138, measured.wpm.toInt())
        assertEquals(5, measured.pauseCount)
        assertEquals(7, measured.fillerCount)
    }

    @Test
    fun aChatAnswerHasNoMeasuredValues() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        val viewModel = evaluate(SavedStateHandle(mapOf("turnId" to "turn_x")), answerSessions())
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.measured)
    }

    @Test
    fun aSavedAssessmentIsShownWithTheTranscriptItWasMadeFrom() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        val viewModel = evaluate(SavedStateHandle(mapOf("recordingId" to "rec_001")), FakeSessionRepository())
        advanceUntilIdle()
        assertEquals(sampleAnswer, viewModel.uiState.value.userAnswer)
        assertNotNull(viewModel.uiState.value.assessment)
    }

    @Test
    fun aSecondAttemptAtAnExerciseIsComparedWithTheFirst() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        fakeRecordingRepo.recording = RecordingItem(id = "rec_001", filePath = "", durationMs = 60_000L)
        fakeRecordingRepo.words = List(40) { AsrWord("w$it", it * 100L, it * 100L + 80) }
        fakeRecordingRepo.report = speechReport()
        val sessions = FakeSessionRepository(
            sessions = listOf(
                com.assistant.domain.practice.PracticeSessions.create("rec_000", "ex-concise-pitch", 0L, 1L),
                com.assistant.domain.practice.PracticeSessions.create("rec_001", "ex-concise-pitch", 10L, 11L)
            )
        )
        val viewModel = EvaluationViewModel(
            savedStateHandle = SavedStateHandle(mapOf("recordingId" to "rec_001")),
            evaluateCommunicationUseCase = useCase,
            evaluationRepository = fakeEvaluationRepo,
            coachingPackRepository = fakeCoachingPackRepo,
            recordingRepository = fakeRecordingRepo,
            sessionRepository = sessions,
            loadAttemptComparison = com.assistant.domain.attempt.LoadAttemptComparisonUseCase(fakeRecordingRepo, fakeEvaluationRepo, sessions)
        )
        advanceUntilIdle()
        val comparison = viewModel.uiState.value.comparison as com.assistant.domain.attempt.AttemptComparison.Comparable
        assertEquals("rec_000", comparison.previous.recordingId)
    }

    @Test
    fun aChatAnswerHasNothingToCompare() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        val sessions = answerSessions()
        val viewModel = EvaluationViewModel(
            savedStateHandle = SavedStateHandle(mapOf("turnId" to "turn_x")),
            evaluateCommunicationUseCase = useCase,
            evaluationRepository = fakeEvaluationRepo,
            coachingPackRepository = fakeCoachingPackRepo,
            recordingRepository = fakeRecordingRepo,
            sessionRepository = sessions,
            loadAttemptComparison = com.assistant.domain.attempt.LoadAttemptComparisonUseCase(fakeRecordingRepo, fakeEvaluationRepo, sessions)
        )
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.comparison)
    }

    @Test
    fun aChatAnswerHasNoExerciseToPractiseAgain() = runTest(testDispatcher) {
        fakeEvaluationRepo.saved.add(savedRecordingAssessment())
        val viewModel = evaluate(SavedStateHandle(mapOf("turnId" to "turn_x")), answerSessions())
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.practiseAgainExerciseId)
    }

    @Test
    fun anEvaluationWithNeitherTurnNorRecordingHasNothingToEvaluate() = runTest(testDispatcher) {
        val viewModel = evaluate(SavedStateHandle(), FakeSessionRepository())
        advanceUntilIdle()
        assertEquals("", viewModel.uiState.value.userAnswer)
        assertNull(viewModel.uiState.value.assessment)
        // Opened from Recordings for a recording without a transcript: the screen says why (PLAN.md U2c).
        assertEquals(com.assistant.ui.UiText.of(com.assistant.R.string.evaluation_error_no_answer), viewModel.uiState.value.errorMessage)
    }

    @Test
    fun aFailedEvaluationOfARecordingCanBeRunAgainWithoutRecording() = runTest(testDispatcher) {
        fakeLlmEngine.output = "not json"
        val viewModel = evaluate(SavedStateHandle(mapOf("recordingId" to "rec_001")), FakeSessionRepository())
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(fakeEvaluationRepo.saved.isEmpty())

        // Opening the recording later (from Recordings or History) or Retry evaluates the saved transcript.
        fakeLlmEngine.output = sampleJson
        viewModel.retryEvaluation()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.errorMessage)
        assertNotNull(state.assessment)
        assertEquals(1, fakeEvaluationRepo.saved.size)
        assertEquals(true, state.stages?.isFinished)
    }

    private fun evaluate(handle: SavedStateHandle, sessions: FakeSessionRepository) = EvaluationViewModel(
        savedStateHandle = handle,
        evaluateCommunicationUseCase = useCase,
        evaluationRepository = fakeEvaluationRepo,
        coachingPackRepository = fakeCoachingPackRepo,
        recordingRepository = fakeRecordingRepo,
        sessionRepository = sessions
    )

    @Test
    fun testChatTurnEvaluationIsFiledUnderTheTurnsSession() = runTest(testDispatcher) {
        fakeLlmEngine.output = sampleTextJson
        val turn = com.assistant.domain.session.Turn(
            id = "turn_9", sessionId = "chat_session_1", turnIndex = 0,
            role = com.assistant.domain.session.TurnRole.USER, text = sampleAnswer
        )

        evaluate(
            SavedStateHandle(mapOf("turnId" to "turn_9")),
            FakeSessionRepository(turns = listOf(turn))
        )
        advanceUntilIdle()

        assertEquals(listOf<String?>("chat_session_1"), fakeEvaluationRepo.sessionIds)
    }

    @Test
    fun testPracticeRecordingEvaluationIsFiledUnderItsPracticeSession() = runTest(testDispatcher) {
        fakeLlmEngine.output = sampleJson
        val session = com.assistant.domain.practice.PracticeSessions.create("rec_7", "explain_60s", 0, 60_000)

        evaluate(
            SavedStateHandle(mapOf("recordingId" to "rec_7")),
            FakeSessionRepository(sessions = listOf(session))
        )
        advanceUntilIdle()

        assertEquals(listOf<String?>(session.id), fakeEvaluationRepo.sessionIds)
    }

    @Test
    fun aStoryRecordingIsScoredWithTheStoryPromptAndAnOrdinaryOneIsNot() = runTest(testDispatcher) {
        val story = com.assistant.domain.practice.PracticeSessions.create("rec_s", "story_tell_moment", 0, 60_000)
        evaluate(SavedStateHandle(mapOf("recordingId" to "rec_s")), FakeSessionRepository(sessions = listOf(story)))
        advanceUntilIdle()
        assertEquals(
            com.assistant.domain.prompt.PromptConstants.STORY_EVALUATION_SYSTEM_PROMPT,
            fakeLlmEngine.requests.first().messages.first().content
        )

        fakeLlmEngine.requests.clear()
        val drill = com.assistant.domain.practice.PracticeSessions.create("rec_d", "explain_60s", 0, 60_000)
        evaluate(SavedStateHandle(mapOf("recordingId" to "rec_d")), FakeSessionRepository(sessions = listOf(drill)))
        advanceUntilIdle()
        assertEquals(
            com.assistant.domain.prompt.PromptConstants.COMMUNICATION_EVALUATION_SYSTEM_PROMPT,
            fakeLlmEngine.requests.first().messages.first().content
        )
    }

    @Test
    fun testRecordingWithoutAPracticeSessionHasNoSession() = runTest(testDispatcher) {
        fakeLlmEngine.output = sampleJson

        evaluate(SavedStateHandle(mapOf("recordingId" to "old_rec")), FakeSessionRepository())
        advanceUntilIdle()

        assertEquals(listOf<String?>(null), fakeEvaluationRepo.sessionIds)
    }

    @Test
    fun testAutoStartEvaluationWhenAnswerProvided() = runTest(testDispatcher) {
        fakeLlmEngine.output = sampleTextJson

        val viewModel = evaluate(SavedStateHandle(mapOf("turnId" to ANSWER_TURN_ID)), answerSessions())

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.assessment)
        assertEquals(1, state.assessment?.report?.dimensions?.size)
        assertEquals(4, state.assessment?.report?.dimensions?.first()?.band)
        assertNull(state.errorMessage)
        // Every AI feedback step was done, including saving.
        assertEquals(true, state.stages?.isFinished)
        assertEquals(
            com.assistant.domain.common.StageStatus.DONE,
            state.stages?.statusOf(com.assistant.domain.common.ProcessingStage.SAVING_FEEDBACK)
        )
    }

    @Test
    fun testEvaluationErrorState() = runTest(testDispatcher) {
        // Output with invalid schema
        fakeLlmEngine.output = "{ invalid json"

        val viewModel = evaluate(SavedStateHandle(mapOf("turnId" to ANSWER_TURN_ID)), answerSessions())

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.assessment)
        assertNotNull(state.errorMessage)
        // Output that fails validation twice is a typed failure, so the screen shows plain text.
        org.junit.Assert.assertTrue(state.errorIsInvalidOutput)
        // The screen names the step that failed: the second check of the AI's output (PLAN.md U2b).
        assertEquals(com.assistant.domain.common.ProcessingStage.CHECKING_FEEDBACK, state.stages?.failedStage)
        assertEquals(2, state.stages?.attempt)
    }

    @Test
    fun testCancelEvaluation() = runTest(testDispatcher) {
        val viewModel = evaluate(SavedStateHandle(mapOf("turnId" to ANSWER_TURN_ID)), answerSessions())

        viewModel.cancelEvaluation()
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
    }

    private class FakeLearningRepo : LearningRepository {
        var lastFeedback: Pair<String, EvidenceQuality>? = null

        override fun getSkillsFlow(): Flow<List<Skill>> = MutableStateFlow(emptyList())
        override fun getSkill(id: String): Flow<Skill?> = MutableStateFlow(null)
        override suspend fun saveSkill(skill: Skill) {}
        override suspend fun recordObservations(observations: List<SkillObservation>) {}
        override suspend fun getObservationsForSkill(skillId: String): List<SkillObservation> = emptyList()
        override suspend fun getAllObservations(): List<SkillObservation> = emptyList()
        override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = MutableStateFlow(emptyList())
        override suspend fun getConfirmedMemoryItems(): List<MemoryItem> = emptyList()
        override suspend fun saveMemoryItem(item: MemoryItem): String = item.id
        override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {}
        override suspend fun deleteMemoryItem(id: String) {}
        override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) {}
        override suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence> = emptyList()
        override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = MutableStateFlow(emptyList())
        override suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard> = emptyList()
        override suspend fun saveReviewCard(card: ReviewCard) {}
        override suspend fun deleteReviewCard(id: String) {}
        override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = MutableStateFlow(emptyList())
        override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) {}
        override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = emptyList()
        override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) {
            lastFeedback = Pair(assessmentId, quality)
        }
        override suspend fun dismissSkill(skillId: String, nowMs: Long) = Unit
        override suspend fun restoreSkill(skillId: String) = Unit
        override suspend fun clearAll() {}
    }

    @Test
    fun testSubmitAssessmentFeedback() = runTest(testDispatcher) {
        val existingRecord = AssessmentRecord(
            id = "assess_feedback_001",
            turnId = "turn_001",
            kind = AssessmentKind.COMMUNICATION,
            rubricId = "rubric-communication-f4",
            rubricVersion = "1.0.0",
            packId = "pack-communication",
            packVersion = "1.0.0",
            promptVersion = "1.0.0",
            modelId = "smollm2-1.7b",
            samplingParameters = "{}",
            evidence = listOf("evidence"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(DimensionScore("logical_structure", 4, listOf("evidence"), "rationale")),
                strengths = emptyList(),
                problems = emptyList(),
                exerciseId = "ex-concise-pitch",
                notAssessable = emptyList()
            ),
            createdAtMs = 1000L
        )
        fakeEvaluationRepo.saved.add(existingRecord)

        val fakeLearningRepo = FakeLearningRepo()
        val handle = SavedStateHandle(mapOf("recordingId" to "rec_001"))
        val viewModel = EvaluationViewModel(
            savedStateHandle = handle,
            evaluateCommunicationUseCase = useCase,
            evaluationRepository = fakeEvaluationRepo,
            coachingPackRepository = fakeCoachingPackRepo,
            recordingRepository = fakeRecordingRepo,
            learningRepository = fakeLearningRepo
        )
        advanceUntilIdle()

        assertEquals("assess_feedback_001", viewModel.uiState.value.assessment?.id)
        assertEquals(EvidenceQuality.UNRATED, viewModel.uiState.value.feedbackQuality)

        viewModel.submitFeedback(EvidenceQuality.POSITIVE)
        advanceUntilIdle()

        assertEquals(EvidenceQuality.POSITIVE, viewModel.uiState.value.feedbackQuality)
        assertEquals(Pair("assess_feedback_001", EvidenceQuality.POSITIVE), fakeLearningRepo.lastFeedback)

        // Toggle to negative
        viewModel.submitFeedback(EvidenceQuality.NEGATIVE)
        advanceUntilIdle()

        assertEquals(EvidenceQuality.NEGATIVE, viewModel.uiState.value.feedbackQuality)
        assertEquals(Pair("assess_feedback_001", EvidenceQuality.NEGATIVE), fakeLearningRepo.lastFeedback)
    }

    private companion object {
        const val ANSWER_TURN_ID = "turn_answer"
    }
}
