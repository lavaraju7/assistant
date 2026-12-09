package com.assistant.feature.interview

import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluateInterviewContentUseCase
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.interview.InterviewEngine
import com.assistant.domain.interview.InterviewQuestionGenerator
import com.assistant.domain.interview.InterviewMode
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class InterviewViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLlmEngine : LlmEngine {
        val outputsQueue = mutableListOf<String>()
        val requests = mutableListOf<GenerationRequest>()
        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()
        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            _state.value = EngineState.Ready(model.id)
            return LoadResult.Success(model.id)
        }
        override fun generate(request: GenerationRequest): Flow<Token> = flow {
            requests.add(request)
            val output = if (outputsQueue.isNotEmpty()) outputsQueue.removeAt(0) else "{}"
            output.chunked(10).forEachIndexed { index, chunk -> emit(Token(chunk, index)) }
        }
        override suspend fun unload() { _state.value = EngineState.Unloaded }
    }

    private class FakeSessionRepository : SessionRepository {
        val sessions = mutableMapOf<String, Session>()
        val turns = mutableMapOf<String, MutableList<Turn>>()
        override fun getAllSessions(): Flow<List<Session>> = flowOf(sessions.values.toList())
        override fun getTurnsForSession(sessionId: String): Flow<List<Turn>> = flowOf(turns[sessionId] ?: emptyList())
        override suspend fun getSession(id: String): Session? = sessions[id]
        override suspend fun getTurn(id: String): Turn? = turns.values.flatten().firstOrNull { it.id == id }
        override suspend fun saveSession(session: Session) { sessions[session.id] = session }
        override suspend fun saveTurn(turn: Turn) {
            check(sessions.containsKey(turn.sessionId)) {
                "FK violation: saving a Turn for session '${turn.sessionId}' before that session exists"
            }
            turns.getOrPut(turn.sessionId) { mutableListOf() }.add(turn)
        }
        override suspend fun deleteTurn(id: String) { turns.values.forEach { it.removeIf { t -> t.id == id } } }
        override suspend fun deleteSession(id: String) { sessions.remove(id) }
        override suspend fun clearAll() { sessions.clear(); turns.clear() }
    }

    private class FakeEvaluationRepository : EvaluationRepository {
        val saved = mutableListOf<AssessmentRecord>()
        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> {
            saved.add(record); return DomainResult.Success(Unit)
        }
        override suspend fun getAssessment(id: String): AssessmentRecord? = saved.find { it.id == id }
        override suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord> = saved
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(saved)
        override suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord> = saved.filter { it.turnId == turnId }
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(saved)
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> { saved.removeIf { it.id == id }; return DomainResult.Success(Unit) }
    }

    private class FakeModelRepository : ModelRepository {
        var chatModel: InstalledModel? = InstalledModel(
            id = "test-chat-model", role = ModelRole.CHAT, runtime = "llama.cpp",
            displayName = "Test Model", fileName = "test.gguf", path = "/data/models/test.gguf",
            sizeBytes = 1000L, sha256 = "dummy", status = ModelStatus.INSTALLED, license = "MIT"
        )
        override fun getInstalledModels(): Flow<List<InstalledModel>> = flowOf(listOfNotNull(chatModel))
        override suspend fun getInstalledModel(id: String): InstalledModel? = chatModel
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> =
            if (role == ModelRole.CHAT) listOfNotNull(chatModel) else emptyList()
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }

    private class FakeKnowledgeRepository : com.assistant.domain.knowledge.KnowledgeRepository {
        override fun observeDocuments() = flowOf(emptyList<com.assistant.domain.knowledge.KnowledgeDocument>())
        override suspend fun getDocument(id: String) = null
        override suspend fun saveDocument(document: com.assistant.domain.knowledge.KnowledgeDocument) {}
        override suspend fun updateStatus(id: String, status: com.assistant.domain.knowledge.DocumentStatus, failureReason: String?) {}
        override suspend fun saveAnalysis(id: String, metadata: com.assistant.domain.knowledge.DocumentMetadata, quality: com.assistant.domain.knowledge.DocumentQuality) {}
        override suspend fun getChunks(documentId: String) = emptyList<com.assistant.domain.knowledge.EmbeddedChunk>()
        override suspend fun getRetrievalCandidates() = emptyList<com.assistant.domain.knowledge.RetrievalCandidate>()
        override suspend fun getChunkEmbeddingModelIds() = emptyMap<String, Set<String>>()
        override suspend fun saveChunks(chunks: List<com.assistant.domain.knowledge.EmbeddedChunk>) {}
        override suspend fun clearChunks(documentId: String) {}
        override suspend fun deleteDocument(id: String) {}
    }

    private class FakeTtsEngine : com.assistant.domain.speech.TtsEngine {
        override val available: Boolean = false
        override suspend fun speak(text: String) {}
        override fun stop() {}
    }

    private class FakeCoachingPackRepository : CoachingPackRepository {
        override fun getInstalledPacks(): Flow<List<CoachingPack>> = flowOf(BuiltInPacks.ALL_BUILT_IN_PACKS)
        override suspend fun getPack(id: String, version: String?): CoachingPack? = BuiltInPacks.ALL_BUILT_IN_PACKS.find { it.id == id }
        override fun getActivePack(): Flow<CoachingPack?> = flowOf(BuiltInPacks.COMMUNICATION_MASTERY_PACK)
        override suspend fun setActivePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> = DomainResult.Failure("unused")
        override suspend fun deletePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private lateinit var fakeLlmEngine: FakeLlmEngine
    private lateinit var fakeSessionRepository: FakeSessionRepository
    private lateinit var fakeEvaluationRepository: FakeEvaluationRepository
    private lateinit var fakeModelRepository: FakeModelRepository
    private lateinit var fakeCoachingPackRepository: FakeCoachingPackRepository
    private lateinit var viewModel: InterviewViewModel

    @Before
    fun setup() {
        kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
        fakeLlmEngine = FakeLlmEngine()
        fakeSessionRepository = FakeSessionRepository()
        fakeEvaluationRepository = FakeEvaluationRepository()
        fakeModelRepository = FakeModelRepository()
        fakeCoachingPackRepository = FakeCoachingPackRepository()

        val interviewEngine = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(fakeLlmEngine)
        )
        val contentUseCase = EvaluateInterviewContentUseCase(fakeLlmEngine, fakeEvaluationRepository, fakeModelRepository)
        val communicationUseCase = EvaluateCommunicationUseCase(fakeLlmEngine, fakeCoachingPackRepository, fakeEvaluationRepository, fakeModelRepository)

        viewModel = InterviewViewModel(
            savedStateHandle = SavedStateHandle(mapOf("mode" to InterviewMode.TECHNICAL.name)),
            interviewEngine = interviewEngine,
            evaluateInterviewContentUseCase = contentUseCase,
            evaluateCommunicationUseCase = communicationUseCase,
            coachingPackRepository = fakeCoachingPackRepository,
            modelRepository = fakeModelRepository,
            knowledgeRepository = FakeKnowledgeRepository(),
            ttsEngine = FakeTtsEngine()
        )
    }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun testInitLoadsTechnicalPacksByDefault() = runTest(testDispatcher) {
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertTrue(state.hasChatModel)
        assertEquals(3, state.availablePacks.size) // technical, system-design, senior-engineer
        assertEquals("pack-technical-interview", state.selectedPackId)
    }

    @Test
    fun testTtsUnavailableHidesReadAloudAndSpeakIsANoOp() = runTest(testDispatcher) {
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.ttsAvailable) // FakeTtsEngine.available = false

        fakeLlmEngine.outputsQueue.add("What is an index?")
        viewModel.updateTopic("Databases")
        viewModel.startInterview()
        advanceUntilIdle()
        viewModel.speakCurrentQuestion() // must not throw or change state when TTS has no offline voice
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSpeaking)
    }

    private fun resumingViewModel(sessionId: String) = InterviewViewModel(
        savedStateHandle = SavedStateHandle(mapOf("mode" to InterviewMode.TECHNICAL.name, "sessionId" to sessionId)),
        interviewEngine = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(fakeLlmEngine)
        ),
        evaluateInterviewContentUseCase = EvaluateInterviewContentUseCase(fakeLlmEngine, fakeEvaluationRepository, fakeModelRepository),
        evaluateCommunicationUseCase = EvaluateCommunicationUseCase(fakeLlmEngine, fakeCoachingPackRepository, fakeEvaluationRepository, fakeModelRepository),
        coachingPackRepository = fakeCoachingPackRepository,
        modelRepository = fakeModelRepository,
        knowledgeRepository = FakeKnowledgeRepository(),
        ttsEngine = FakeTtsEngine()
    )

    @Test
    fun testOpeningWithASessionIdResumesAtTheWaitingQuestion() = runTest(testDispatcher) {
        advanceUntilIdle()
        fakeLlmEngine.outputsQueue.add("What is an index?")
        viewModel.updateTopic("Databases")
        viewModel.startInterview()
        advanceUntilIdle()
        val sessionId = viewModel.uiState.value.sessionId!!

        // The app is closed and the interview is reopened from History or Home.
        val resumed = resumingViewModel(sessionId)
        advanceUntilIdle()

        val state = resumed.uiState.value
        assertEquals(InterviewScreenPhase.ASKING, state.screenPhase)
        assertEquals(sessionId, state.sessionId)
        assertEquals("What is an index?", state.currentQuestionText)
        assertEquals("Databases", state.topic)
        assertEquals("pack-technical-interview", state.selectedPackId)

        // Answering works: the pack was restored, so submit is not a no-op.
        fakeLlmEngine.outputsQueue.add("""{"action":"next","reason":"ok"}""")
        fakeLlmEngine.outputsQueue.add("What is a B-tree?")
        resumed.updateAnswerInput("An index speeds up lookups at the cost of writes.")
        resumed.submitAnswer()
        advanceUntilIdle()
        assertTrue(fakeSessionRepository.turns.getValue(sessionId).any { it.text.startsWith("An index speeds up") })
    }

    @Test
    fun testOpeningWithAnUnknownSessionIdShowsAnError() = runTest(testDispatcher) {
        val resumed = resumingViewModel("missing")
        advanceUntilIdle()
        assertEquals(InterviewScreenPhase.CONFIGURING, resumed.uiState.value.screenPhase)
        assertTrue(resumed.uiState.value.errorMessage != null)
    }

    @Test
    fun testSelectBehaviouralModeFiltersToLeadershipPack() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.selectMode(InterviewMode.BEHAVIOURAL)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(1, state.availablePacks.size)
        assertEquals("pack-leadership-communication", state.selectedPackId)
    }

    @Test
    fun testFullHappyPath_StartAnswerEvaluateComplete() = runTest(testDispatcher) {
        advanceUntilIdle()
        fakeLlmEngine.outputsQueue.add("How do B-tree indices improve query performance?")

        viewModel.updateTopic("Databases")
        viewModel.selectTargetQuestionCount(3) // start() only accepts preset counts in the UI; use its setter directly
        viewModel.selectTargetQuestionCount(1)
        viewModel.startInterview()
        advanceUntilIdle()

        var state = viewModel.uiState.value
        assertEquals(InterviewScreenPhase.ASKING, state.screenPhase)
        assertTrue(state.currentQuestionText.isNotBlank())
        assertTrue(state.sessionId != null)

        viewModel.updateAnswerInput(
            "We profiled queries with EXPLAIN QUERY PLAN, found missing indices on foreign keys, and added compound indices for frequent multi-column filters."
        )

        fakeLlmEngine.outputsQueue.add("""{"action":"next","reason":"Sufficient detail given."}""")
        fakeLlmEngine.outputsQueue.add(
            """
            {
              "dimensions": [
                { "key": "technical_correctness", "band": 4, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Correct." },
                { "key": "conceptual_understanding", "band": 4, "evidence": ["found missing indices on foreign keys"], "rationale": "Understands indexing." },
                { "key": "depth", "band": 3, "evidence": ["We profiled queries with EXPLAIN QUERY PLAN"], "rationale": "Reasonable depth." },
                { "key": "problem_solving_approach", "band": 4, "evidence": ["We profiled queries with EXPLAIN QUERY PLAN"], "rationale": "Measurement first." },
                { "key": "trade_off_analysis", "band": 3, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Some trade-off awareness." }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-interview-tradeoff",
              "not_assessable": ["completeness"]
            }
            """.trimIndent()
        )
        fakeLlmEngine.outputsQueue.add(
            """
            {
              "dimensions": [
                { "key": "logical_structure", "band": 4, "evidence": ["We profiled queries with EXPLAIN QUERY PLAN, found missing indices on foreign keys, and added compound indices for frequent multi-column filters."], "rationale": "Clear sequence." },
                { "key": "clarity", "band": 4, "evidence": ["found missing indices on foreign keys"], "rationale": "Clear." },
                { "key": "conciseness", "band": 4, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Concise." },
                { "key": "articulation", "band": 4, "evidence": ["We profiled queries with EXPLAIN QUERY PLAN"], "rationale": "Precise." },
                { "key": "vocabulary", "band": 4, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Accurate terms." },
                { "key": "grammar", "band": 5, "evidence": ["found missing indices on foreign keys"], "rationale": "Correct." },
                { "key": "transitions", "band": 4, "evidence": ["We profiled queries with EXPLAIN QUERY PLAN, found missing indices on foreign keys"], "rationale": "Smooth." },
                { "key": "explanation_quality", "band": 4, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Explains mechanism." }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-pitch",
              "not_assessable": ["storytelling", "sentence_construction"]
            }
            """.trimIndent()
        )

        viewModel.submitAnswer()
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertEquals(InterviewScreenPhase.COMPLETED, state.screenPhase)
        assertEquals(2, fakeEvaluationRepository.saved.size) // one content, one communication assessment
        assertTrue(fakeEvaluationRepository.saved.any { it.kind == com.assistant.domain.evaluation.AssessmentKind.CONTENT })
        assertTrue(fakeEvaluationRepository.saved.any { it.kind == com.assistant.domain.evaluation.AssessmentKind.COMMUNICATION })
    }

    // --- P2.4: topic suggestions, weak topics first (decision 60) ---

    @Test
    fun testWeakTopicsAreSuggestedFirst() = runTest(testDispatcher) {
        fun topic(name: String, level: Double) = com.assistant.domain.learning.Skill(
            "topic:${name.lowercase()}", com.assistant.domain.learning.SkillCategory.TOPIC_KNOWLEDGE, name,
            level = level, isProvisional = false, observationCount = 3, sessionCount = 2
        )
        val learning = com.assistant.feature.plan.InMemoryLearningRepository(listOf(topic("Caching", 4.0), topic("Databases", 2.0)))
        val vm = InterviewViewModel(
            savedStateHandle = SavedStateHandle(mapOf("mode" to InterviewMode.TECHNICAL.name)),
            interviewEngine = InterviewEngine(
                sessionRepository = fakeSessionRepository,
                modelRepository = fakeModelRepository,
                generator = InterviewQuestionGenerator(fakeLlmEngine)
            ),
            evaluateInterviewContentUseCase = EvaluateInterviewContentUseCase(fakeLlmEngine, fakeEvaluationRepository, fakeModelRepository),
            evaluateCommunicationUseCase = EvaluateCommunicationUseCase(fakeLlmEngine, fakeCoachingPackRepository, fakeEvaluationRepository, fakeModelRepository),
            coachingPackRepository = fakeCoachingPackRepository,
            modelRepository = fakeModelRepository,
            knowledgeRepository = FakeKnowledgeRepository(),
            ttsEngine = FakeTtsEngine(),
            learningRepository = learning
        )
        advanceUntilIdle()
        val suggestions = vm.uiState.value.topicSuggestions
        assertEquals(listOf("Databases", "Caching"), suggestions.map { it.topic })
        assertTrue(suggestions.first().isWeak)
    }

    // --- P2.5: styles, loops, hints, spoken answers ---

    private class InMemoryInterviewPreferences : com.assistant.domain.interview.InterviewPreferencesRepository {
        val styles = mutableMapOf<String, com.assistant.domain.interview.InterviewerStyle>()
        var liveCoach = false
        override suspend fun styleFor(sessionMode: String) = styles[sessionMode]
        override suspend fun setStyle(sessionMode: String, style: com.assistant.domain.interview.InterviewerStyle?) {
            if (style == null) styles.remove(sessionMode) else styles[sessionMode] = style
        }
        override suspend fun liveCoachInInterviews() = liveCoach
        override suspend fun setLiveCoachInInterviews(enabled: Boolean) { liveCoach = enabled }
        override suspend fun reset() { styles.clear(); liveCoach = false }
    }

    private class FakeSpokenAnswers : com.assistant.speech.SpokenAnswerInput {
        var liveCoachRequested: Boolean? = null
        override suspend fun canTranscribe() = true
        override suspend fun hasConsent() = true
        override suspend fun grantConsent() {}
        override suspend fun record(liveCoach: Boolean, onNudge: (com.assistant.domain.speech.live.LiveNudge) -> Unit, onElapsedMs: (Long) -> Unit) {
            liveCoachRequested = liveCoach
            onElapsedMs(3_000)
            kotlinx.coroutines.awaitCancellation()
        }
        override suspend fun stop() = com.assistant.speech.SpokenAnswerRecording("/rec.encwav", 3_000, emptyList())
        override suspend fun transcribe(
            recording: com.assistant.speech.SpokenAnswerRecording,
            sessionId: String,
            onProgress: (com.assistant.ui.UiText) -> Unit
        ): com.assistant.speech.SpeechAnalysisPipeline.Result {
            val report = com.assistant.domain.speech.metrics.SpeechMetricsCalculator.compute(
                pcm = ShortArray(16000 * 3),
                totalDurationMs = 3_000,
                segments = emptyList(),
                words = emptyList(),
                capabilities = com.assistant.domain.speech.AsrCapabilities(wordTimestamps = true, confidence = true, punctuation = true, keepsFillers = true)
            )
            return com.assistant.speech.SpeechAnalysisPipeline.Result("rec-1", "An index speeds up reads", report)
        }
    }

    private fun p25ViewModel(
        preferences: InMemoryInterviewPreferences? = null,
        spoken: com.assistant.speech.SpokenAnswerInput? = null,
        args: Map<String, Any?> = mapOf("mode" to InterviewMode.TECHNICAL.name)
    ) = InterviewViewModel(
        savedStateHandle = SavedStateHandle(args),
        interviewEngine = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(
                llmEngine = fakeLlmEngine,
                evaluationRepository = fakeEvaluationRepository
            ),
            coachingPackRepository = fakeCoachingPackRepository
        ),
        evaluateInterviewContentUseCase = EvaluateInterviewContentUseCase(fakeLlmEngine, fakeEvaluationRepository, fakeModelRepository),
        evaluateCommunicationUseCase = EvaluateCommunicationUseCase(fakeLlmEngine, fakeCoachingPackRepository, fakeEvaluationRepository, fakeModelRepository),
        coachingPackRepository = fakeCoachingPackRepository,
        modelRepository = fakeModelRepository,
        knowledgeRepository = FakeKnowledgeRepository(),
        ttsEngine = FakeTtsEngine(),
        evaluationRepository = fakeEvaluationRepository,
        interviewPreferences = preferences,
        spokenAnswers = spoken
    )

    @Test
    fun testStyleIsRememberedPerMode() = runTest(testDispatcher) {
        val preferences = InMemoryInterviewPreferences()
        val vm = p25ViewModel(preferences)
        advanceUntilIdle()
        vm.selectStyle(com.assistant.domain.interview.InterviewerStyle.STRICT_INTERVIEWER)
        fakeLlmEngine.outputsQueue.add("What is an index?")
        vm.updateTopic("Databases")
        vm.startInterview()
        advanceUntilIdle()
        assertEquals(com.assistant.domain.interview.InterviewerStyle.STRICT_INTERVIEWER, preferences.styles["technical"])

        val next = p25ViewModel(preferences)
        advanceUntilIdle()
        assertEquals(com.assistant.domain.interview.InterviewerStyle.STRICT_INTERVIEWER, next.uiState.value.style)
        next.selectMode(InterviewMode.BEHAVIOURAL)
        advanceUntilIdle()
        assertEquals(null, next.uiState.value.style)
    }

    @Test
    fun testLoopShowsStagesAndScoresAFinishedStageInTheBackground() = runTest(testDispatcher) {
        val vm = p25ViewModel(args = mapOf("mode" to InterviewMode.TECHNICAL.name, "loop" to "loop_software_engineer"))
        advanceUntilIdle()
        assertEquals(InterviewSetupKind.LOOP, vm.uiState.value.setupKind)
        assertTrue(vm.uiState.value.canStart.not()) // a focus is needed

        fakeLlmEngine.outputsQueue.add("Tell me about your recent work.")
        vm.updateTopic("payments")
        vm.startInterview()
        advanceUntilIdle()
        var stage = vm.uiState.value.stage!!
        assertEquals(1, stage.number)
        assertEquals(5, stage.count)
        assertEquals("Warm-up", stage.title)

        // Answer the warm-up: the interviewer moves on, which ends stage 1.
        fakeLlmEngine.outputsQueue.add("""{"action":"next","reason":"ok"}""")
        fakeLlmEngine.outputsQueue.add("What is an idempotency key?")
        val callsBefore = fakeLlmEngine.requests.size
        vm.updateAnswerInput("I build payment services in Kotlin.")
        vm.submitAnswer()
        advanceUntilIdle()

        stage = vm.uiState.value.stage!!
        assertEquals(2, stage.number)
        assertEquals("Technical", stage.title)
        assertEquals("What is an idempotency key?", vm.uiState.value.currentQuestionText)
        // Decide, the next question, then content and communication scoring of stage 1.
        assertTrue(fakeLlmEngine.requests.size - callsBefore >= 4)
        assertEquals(0, vm.uiState.value.pendingStageEvaluations)
    }

    @Test
    fun testHintIsOfferedOnceForAMentor() = runTest(testDispatcher) {
        val vm = p25ViewModel()
        advanceUntilIdle()
        vm.selectStyle(com.assistant.domain.interview.InterviewerStyle.PATIENT_MENTOR)
        fakeLlmEngine.outputsQueue.add("What is an index?")
        vm.updateTopic("Databases")
        vm.startInterview()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hintAvailable)

        fakeLlmEngine.outputsQueue.add("Think about how lookups scale with table size.")
        vm.requestHint()
        advanceUntilIdle()
        assertEquals("Think about how lookups scale with table size.", vm.uiState.value.hintText)
        assertFalse(vm.uiState.value.hintAvailable)
    }

    @Test
    fun testStrictInterviewerOffersNoHint() = runTest(testDispatcher) {
        val vm = p25ViewModel()
        advanceUntilIdle()
        vm.selectStyle(com.assistant.domain.interview.InterviewerStyle.STRICT_INTERVIEWER)
        fakeLlmEngine.outputsQueue.add("What is an index?")
        vm.updateTopic("Databases")
        vm.startInterview()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.hintAvailable)
    }

    @Test
    fun testSpokenAnswerFillsTheFieldAndIsSubmittedWithItsRecording() = runTest(testDispatcher) {
        val spoken = FakeSpokenAnswers()
        val vm = p25ViewModel(spoken = spoken)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.voiceAvailable)
        fakeLlmEngine.outputsQueue.add("What is an index?")
        vm.updateTopic("Databases")
        vm.selectTargetQuestionCount(1)
        vm.startInterview()
        advanceUntilIdle()

        vm.updatePermissionStatus(true)
        vm.onAnswerAloudTapped(onRequestPermission = {})
        advanceUntilIdle()
        assertEquals(VoiceState.RECORDING, vm.uiState.value.voiceState)
        assertEquals(false, spoken.liveCoachRequested) // off by default (decision 67)
        assertEquals(3L, vm.uiState.value.recordingSeconds)

        vm.stopRecordingAndTranscribe()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(VoiceState.IDLE, state.voiceState)
        assertEquals("An index speeds up reads", state.answerInput)
        assertEquals("rec-1", state.answerRecordingId)

        fakeLlmEngine.outputsQueue.add("""{"action":"next","reason":"ok"}""")
        vm.submitAnswer()
        advanceUntilIdle()
        val sessionJson = fakeSessionRepository.sessions.getValue(state.sessionId!!).stateJson
        assertTrue(sessionJson!!.contains("rec-1"))
    }

    @Test
    fun testDesignAndCodingAnswersAreJoinedFromTheirFields() {
        val design = InterviewUiState(
            stage = StageProgress(4, 5, "System design", com.assistant.domain.interview.StageKind.SYSTEM_DESIGN, 1, 1),
            answerInput = "A URL shortener.",
            outlineInputs = mapOf("Requirements" to "100M links", "Scale" to "Read heavy")
        )
        assertEquals("A URL shortener.\n\nRequirements:\n100M links\n\nScale:\nRead heavy", design.composedAnswer)

        val coding = InterviewUiState(
            stage = StageProgress(3, 5, "Coding discussion", com.assistant.domain.interview.StageKind.CODING, 1, 1),
            answerInput = "Two pointers, O(n).",
            codeInput = "fun f() = 1"
        )
        assertTrue(coding.composedAnswer.startsWith("Two pointers, O(n)."))
        assertTrue(coding.composedAnswer.contains("```\nfun f() = 1\n```"))
    }
}
