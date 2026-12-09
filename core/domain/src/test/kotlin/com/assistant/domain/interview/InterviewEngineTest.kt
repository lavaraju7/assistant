package com.assistant.domain.interview

import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.CoachingPack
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

class InterviewEngineTest {

    private class FakeLlmEngine : LlmEngine {
        val outputsQueue = mutableListOf<String>()
        val receivedRequests = mutableListOf<GenerationRequest>()
        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()

        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            _state.value = EngineState.Ready(model.id)
            return LoadResult.Success(model.id)
        }

        override fun generate(request: GenerationRequest): Flow<Token> = flow {
            receivedRequests.add(request)
            val output = if (outputsQueue.isNotEmpty()) outputsQueue.removeAt(0) else "Default question?"
            output.chunked(12).forEachIndexed { index, chunk -> emit(Token(chunk, index)) }
        }

        override suspend fun unload() {
            _state.value = EngineState.Unloaded
        }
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
            // Mirrors the real schema's foreign key (Turn.session_id -> Session.id): the real
            // SQLCipher-backed repository rejects this with a SQLiteConstraintException, which a
            // purely in-memory fake would otherwise silently miss (found via device testing).
            check(sessions.containsKey(turn.sessionId)) {
                "FK violation: saving a Turn for session '${turn.sessionId}' before that session exists"
            }
            turns.getOrPut(turn.sessionId) { mutableListOf() }.add(turn)
        }
        override suspend fun deleteTurn(id: String) {
            turns.values.forEach { list -> list.removeIf { it.id == id } }
        }
        override suspend fun deleteSession(id: String) { sessions.remove(id) }
        override suspend fun clearAll() { sessions.clear(); turns.clear() }
    }

    private class FakeModelRepository : ModelRepository {
        var chatModel: InstalledModel? = InstalledModel(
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

    private lateinit var fakeLlmEngine: FakeLlmEngine
    private lateinit var fakeSessionRepository: FakeSessionRepository
    private lateinit var fakeModelRepository: FakeModelRepository
    private lateinit var engine: InterviewEngine

    private val testPack = CoachingPack(
        id = "pack-technical-interview",
        version = "1.0.0",
        name = "Technical Interview",
        description = "Test pack",
        questionGuidance = "Ask backend engineering questions."
    )

    private fun decideJson(action: String, reason: String = "test reason") =
        """{"action":"$action","reason":"$reason"}"""

    @Before
    fun setup() {
        fakeLlmEngine = FakeLlmEngine()
        fakeSessionRepository = FakeSessionRepository()
        fakeModelRepository = FakeModelRepository()
        engine = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(fakeLlmEngine)
        )
    }

    @Test
    fun testStartCreatesFirstQuestionAndAwaitsAnswer() = runTest {
        fakeLlmEngine.outputsQueue.add("What is a database index?")

        val result = engine.start(
            mode = InterviewMode.TECHNICAL,
            topic = "Databases",
            pack = testPack
        )

        assertTrue(result is DomainResult.Success)
        val snapshot = (result as DomainResult.Success).data
        assertEquals(InterviewPhase.AWAITING_ANSWER, snapshot.state.phase)
        assertEquals(1, snapshot.state.questions.size)
        assertEquals("What is a database index?", snapshot.state.questions[0].questionText)
        assertEquals(0, snapshot.state.questions[0].followUpCount)

        // Persisted
        val persisted = fakeSessionRepository.getSession(snapshot.session.id)
        assertEquals(snapshot.state.phase, engine.resume(snapshot.session.id).let { (it as DomainResult.Success).data.state.phase })
    }

    @Test
    fun testIsAwaitingAnswerUntilTheInterviewEnds() = runTest {
        fakeLlmEngine.outputsQueue.add("What is a database index?")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data
        val saved = fakeSessionRepository.getSession(started.session.id)!!
        assertTrue(engine.isAwaitingAnswer(saved))

        engine.endEarly(started.session.id)

        assertFalse(engine.isAwaitingAnswer(fakeSessionRepository.getSession(started.session.id)!!))
    }

    @Test
    fun testIsAwaitingAnswerIsFalseForOtherSessionsAndCorruptState() {
        val chat = com.assistant.domain.session.Session("c1", com.assistant.domain.session.SessionType.CHAT, "free_chat")
        val corrupt = com.assistant.domain.session.Session(
            "i1", com.assistant.domain.session.SessionType.INTERVIEW, "technical", stateJson = "{not json"
        )
        assertFalse(engine.isAwaitingAnswer(chat))
        assertFalse(engine.isAwaitingAnswer(corrupt))
    }

    @Test
    fun testDecideFollowUpAdvancesSameQuestionRecord() = runTest {
        fakeLlmEngine.outputsQueue.add("What is a database index?")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("How does a B-tree index differ from a hash index?")

        val result = engine.submitAnswer(started.session.id, testPack, "An index speeds up lookups.")
        assertTrue(result is DomainResult.Success)
        val snapshot = (result as DomainResult.Success).data

        assertEquals(1, snapshot.state.questions.size) // still the same question slot
        assertEquals(1, snapshot.state.questions[0].followUpCount)
        assertEquals("How does a B-tree index differ from a hash index?", snapshot.state.questions[0].questionText)
        assertEquals(1, snapshot.state.questions[0].answerTurnIds.size)
    }

    @Test
    fun testFollowUpCapForcesNextAfterTwoFollowUps() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data

        // Follow-up #1
        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-followup-1")
        var snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 1") as DomainResult.Success).data
        assertEquals(1, snapshot.state.questions[0].followUpCount)

        // Follow-up #2 (reaches the cap of 2)
        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-followup-2")
        snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 2") as DomainResult.Success).data
        assertEquals(2, snapshot.state.questions[0].followUpCount)

        // A third follow_up request from the model must be forced to NEXT (budget exhausted)
        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q1")
        snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 3") as DomainResult.Success).data
        assertEquals(2, snapshot.state.questions.size) // moved to a new question record
        assertEquals(1, snapshot.state.questions[1].index)
        assertEquals("Q1", snapshot.state.questions[1].questionText)
    }

    @Test
    fun testChallengeForcedToFollowUpWhenChallengeModeDisabled() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, challengeModeEnabled = false) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("challenge"))
        fakeLlmEngine.outputsQueue.add("A follow-up question instead")

        val snapshot = (engine.submitAnswer(started.session.id, testPack, "answer") as DomainResult.Success).data

        // Challenge mode is off, so the requested challenge downgrades to a follow-up (budget available)
        assertEquals(1, snapshot.state.questions.size)
        assertEquals(1, snapshot.state.questions[0].followUpCount)
        assertEquals(false, snapshot.state.questions[0].challengeUsed)
    }

    @Test
    fun testChallengeHonoredWhenEnabled() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, challengeModeEnabled = true) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("challenge"))
        fakeLlmEngine.outputsQueue.add("But what if the index doesn't fit in memory?")

        val snapshot = (engine.submitAnswer(started.session.id, testPack, "answer") as DomainResult.Success).data

        assertEquals(1, snapshot.state.questions.size)
        assertTrue(snapshot.state.questions[0].challengeUsed)
        assertEquals("But what if the index doesn't fit in memory?", snapshot.state.questions[0].questionText)
    }

    @Test
    fun testNextAdvancesToNewQuestionUntilTargetThenCompletes() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (
            engine.start(InterviewMode.TECHNICAL, "Databases", testPack, targetQuestionCount = 2)
                as DomainResult.Success
            ).data

        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q1")
        var snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 0") as DomainResult.Success).data
        assertEquals(InterviewPhase.AWAITING_ANSWER, snapshot.state.phase)
        assertEquals(2, snapshot.state.questions.size)

        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 1") as DomainResult.Success).data
        assertEquals(InterviewPhase.COMPLETED, snapshot.state.phase)
        assertEquals(2, snapshot.state.questions.size) // no third question generated past the target
        assertTrue(snapshot.session.endedAt != null)
    }

    @Test
    fun testUnparseableDecideOutputFallsBackToNext() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (
            engine.start(InterviewMode.TECHNICAL, "Databases", testPack, targetQuestionCount = 2)
                as DomainResult.Success
            ).data

        fakeLlmEngine.outputsQueue.add("not valid json at all")
        fakeLlmEngine.outputsQueue.add("Q1")
        val snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 0") as DomainResult.Success).data

        assertEquals(2, snapshot.state.questions.size) // defaulted to NEXT rather than stalling
    }

    @Test
    fun testResumeReturnsPersistedStateAfterMultipleTransitions() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-followup")
        engine.submitAnswer(started.session.id, testPack, "answer 1")

        val resumed = engine.resume(started.session.id)
        assertTrue(resumed is DomainResult.Success)
        val state = (resumed as DomainResult.Success).data.state
        assertEquals(1, state.questions[0].followUpCount)
        assertEquals("Q0-followup", state.questions[0].questionText)
        assertEquals(InterviewPhase.AWAITING_ANSWER, state.phase)
    }

    @Test
    fun testSubmitAnswerAfterCompletionFails() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (
            engine.start(InterviewMode.TECHNICAL, "Databases", testPack, targetQuestionCount = 1)
                as DomainResult.Success
            ).data

        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        engine.submitAnswer(started.session.id, testPack, "answer 0")

        val result = engine.submitAnswer(started.session.id, testPack, "too late")
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testJustClosedQuestionCarriesFullAnswerHistoryOnNext() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, targetQuestionCount = 2) as DomainResult.Success).data

        // One follow-up, then NEXT, so the closed record should carry two answers.
        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-followup")
        engine.submitAnswer(started.session.id, testPack, "answer 1")

        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q1")
        val result = engine.submitAnswer(started.session.id, testPack, "answer 2")

        val snapshot = (result as DomainResult.Success).data
        val closed = snapshot.justClosedQuestion
        assertTrue("justClosedQuestion must be set when a question is closed out", closed != null)
        assertEquals(0, closed!!.index)
        assertEquals(listOf("answer 1", "answer 2"), closed.answerTexts)
        assertEquals("Q0", closed.originalQuestionText) // original preserved despite the follow-up overwriting questionText
        assertEquals("Q0-followup", closed.questionText)
    }

    @Test
    fun testJustClosedQuestionNullWhileFollowingUp() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-followup")
        val result = engine.submitAnswer(started.session.id, testPack, "answer 1")

        assertEquals(null, (result as DomainResult.Success).data.justClosedQuestion)
    }

    @Test
    fun testApplyContentBandPersistsDifficultyChange() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data
        assertEquals(InterviewDifficulty.MEDIUM, started.state.difficulty)

        engine.applyContentBand(started.session.id, 5)
        val afterFirst = engine.resume(started.session.id)
        assertEquals(InterviewDifficulty.MEDIUM, (afterFirst as DomainResult.Success).data.state.difficulty)

        engine.applyContentBand(started.session.id, 5)
        val afterSecond = engine.resume(started.session.id)
        assertEquals(InterviewDifficulty.HARD, (afterSecond as DomainResult.Success).data.state.difficulty)
    }

    @Test
    fun testEndEarlyCompletesWithoutGeneratingAnotherQuestion() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, targetQuestionCount = 5) as DomainResult.Success).data

        val result = engine.endEarly(started.session.id)
        assertTrue(result is DomainResult.Success)
        val snapshot = (result as DomainResult.Success).data
        assertEquals(InterviewPhase.COMPLETED, snapshot.state.phase)
        assertEquals(1, snapshot.state.questions.size) // no new question generated
        assertTrue(snapshot.session.endedAt != null)
        assertEquals(1, fakeLlmEngine.receivedRequests.size) // only the initial question; ending early makes no extra LLM call
    }

    // --- Pure difficulty adaptation (F7.7), no LLM/IO involved ---

    @Test
    fun testDifficultyStepsUpAfterTwoConsecutiveHighBands() {
        var state = InterviewState(mode = InterviewMode.TECHNICAL, topic = "x", packId = "p", packVersion = "1", difficulty = InterviewDifficulty.MEDIUM)
        state = engine.recordContentBand(state, 4)
        assertEquals(InterviewDifficulty.MEDIUM, state.difficulty) // one high band is not enough
        state = engine.recordContentBand(state, 5)
        assertEquals(InterviewDifficulty.HARD, state.difficulty)
        assertEquals(0, state.consecutiveHighBands) // counter resets after stepping
    }

    @Test
    fun testDifficultyStepsDownAfterTwoConsecutiveLowBands() {
        var state = InterviewState(mode = InterviewMode.TECHNICAL, topic = "x", packId = "p", packVersion = "1", difficulty = InterviewDifficulty.MEDIUM)
        state = engine.recordContentBand(state, 2)
        assertEquals(InterviewDifficulty.MEDIUM, state.difficulty)
        state = engine.recordContentBand(state, 1)
        assertEquals(InterviewDifficulty.EASY, state.difficulty)
    }

    @Test
    fun testDifficultyNeverExceedsBounds() {
        var state = InterviewState(mode = InterviewMode.TECHNICAL, topic = "x", packId = "p", packVersion = "1", difficulty = InterviewDifficulty.HARD)
        state = engine.recordContentBand(state, 5)
        state = engine.recordContentBand(state, 5)
        assertEquals(InterviewDifficulty.HARD, state.difficulty)

        var easyState = InterviewState(mode = InterviewMode.TECHNICAL, topic = "x", packId = "p", packVersion = "1", difficulty = InterviewDifficulty.EASY)
        easyState = engine.recordContentBand(easyState, 1)
        easyState = engine.recordContentBand(easyState, 1)
        assertEquals(InterviewDifficulty.EASY, easyState.difficulty)
    }

    @Test
    fun testMixedBandsDoNotAccumulateAcrossHighAndLow() {
        var state = InterviewState(mode = InterviewMode.TECHNICAL, topic = "x", packId = "p", packVersion = "1", difficulty = InterviewDifficulty.MEDIUM)
        state = engine.recordContentBand(state, 5) // high: 1
        state = engine.recordContentBand(state, 1) // low breaks the high streak; low: 1
        assertEquals(InterviewDifficulty.MEDIUM, state.difficulty)
        assertEquals(0, state.consecutiveHighBands)
        assertEquals(1, state.consecutiveLowBands)
    }

    // --- M7 Task 7: "from my library" question generation ---

    private val libraryEmbeddingModel = InstalledModel(
        id = "bge-small", role = ModelRole.EMBEDDING, runtime = "llama.cpp", displayName = "bge-small",
        fileName = "bge-small.gguf", path = "/models/bge-small.gguf", sizeBytes = 1, sha256 = "x",
        status = ModelStatus.INSTALLED, license = "MIT"
    )

    private class FakeEmbeddingEngineForInterview : com.assistant.domain.llm.EmbeddingEngine {
        override val dimensions: Int = 2
        override suspend fun load(model: InstalledModel): LoadResult = LoadResult.Success(model.id)
        override suspend fun embed(texts: List<String>): List<FloatArray> = texts.map { floatArrayOf(1f, 0f) }
        override suspend fun unload() {}
    }

    private fun buildRetrieveEvidenceUseCase(matchingChunkText: String): com.assistant.domain.retrieval.RetrieveEvidenceUseCase {
        val chunk = com.assistant.domain.knowledge.DocumentChunk("doc-1", 0, "Library notes", null, matchingChunkText)
        val knowledgeRepository = object : com.assistant.domain.knowledge.KnowledgeRepository {
            override fun observeDocuments() = flowOf(emptyList<com.assistant.domain.knowledge.KnowledgeDocument>())
            override suspend fun getDocument(id: String) = null
            override suspend fun saveDocument(document: com.assistant.domain.knowledge.KnowledgeDocument) {}
            override suspend fun updateStatus(id: String, status: com.assistant.domain.knowledge.DocumentStatus, failureReason: String?) {}
            override suspend fun saveAnalysis(id: String, metadata: com.assistant.domain.knowledge.DocumentMetadata, quality: com.assistant.domain.knowledge.DocumentQuality) {}
            override suspend fun getChunks(documentId: String) = emptyList<com.assistant.domain.knowledge.EmbeddedChunk>()
            override suspend fun getRetrievalCandidates() = (listOf(com.assistant.domain.knowledge.EmbeddedChunk(chunk, floatArrayOf(1f, 0f), "bge-small"))).map { com.assistant.domain.knowledge.RetrievalCandidate(it, "Doc", com.assistant.domain.knowledge.DocumentStatus.READY) }
            override suspend fun getChunkEmbeddingModelIds() = emptyMap<String, Set<String>>()
            override suspend fun saveChunks(chunks: List<com.assistant.domain.knowledge.EmbeddedChunk>) {}
            override suspend fun clearChunks(documentId: String) {}
            override suspend fun deleteDocument(id: String) {}
        }
        return com.assistant.domain.retrieval.RetrieveEvidenceUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = FakeEmbeddingEngineForInterview(),
            modelRepository = object : ModelRepository by fakeModelRepository {
                override suspend fun getInstalledModelsByRole(role: ModelRole) =
                    if (role == ModelRole.EMBEDDING) listOf(libraryEmbeddingModel) else fakeModelRepository.getInstalledModelsByRole(role)
            },
            config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.5f)
        )
    }

    @Test
    fun testUseLibraryIncludesRetrievedEvidenceInQuestionPrompt() = runTest {
        val engineWithLibrary = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(
                llmEngine = fakeLlmEngine,
                retrieveEvidenceUseCase = buildRetrieveEvidenceUseCase("Normalization reduces data redundancy.")
            )
        )
        fakeLlmEngine.outputsQueue.add("What is database normalization?")

        engineWithLibrary.start(InterviewMode.TECHNICAL, "Databases", testPack, useLibrary = true)

        val systemPrompt = fakeLlmEngine.receivedRequests.first().messages.joinToString { it.content }
        assertTrue(systemPrompt.contains("Normalization reduces data redundancy."))
    }

    @Test
    fun testLibraryNotUsedWhenFlagIsOff() = runTest {
        val engineWithLibrary = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(
                llmEngine = fakeLlmEngine,
                retrieveEvidenceUseCase = buildRetrieveEvidenceUseCase("Normalization reduces data redundancy.")
            )
        )
        fakeLlmEngine.outputsQueue.add("What is database normalization?")

        engineWithLibrary.start(InterviewMode.TECHNICAL, "Databases", testPack, useLibrary = false)

        val systemPrompt = fakeLlmEngine.receivedRequests.first().messages.joinToString { it.content }
        assertTrue("Normalization reduces data redundancy." !in systemPrompt)
    }

    @Test
    fun testConfirmedWeaknessInLearningProfileAppearsInQuestionPromptAndProbesWeakness() = runTest {
        val fakeLearningRepo = object : com.assistant.domain.learning.LearningRepository {
            override fun getSkillsFlow(): Flow<List<com.assistant.domain.learning.Skill>> = flowOf(
                listOf(
                    com.assistant.domain.learning.Skill(
                        id = "system_architecture",
                        category = com.assistant.domain.learning.SkillCategory.INTERVIEW_CONTENT,
                        name = "System Architecture",
                        level = 2.1,
                        isProvisional = false,
                        sessionCount = 3
                    )
                )
            )
            override fun getSkill(id: String): Flow<com.assistant.domain.learning.Skill?> = flowOf(null)
            override suspend fun saveSkill(skill: com.assistant.domain.learning.Skill) {}
            override suspend fun recordObservations(observations: List<com.assistant.domain.learning.SkillObservation>) {}
            override suspend fun getObservationsForSkill(skillId: String) = emptyList<com.assistant.domain.learning.SkillObservation>()
            override suspend fun getAllObservations() = emptyList<com.assistant.domain.learning.SkillObservation>()
            override fun getMemoryItemsFlow() = flowOf(emptyList<com.assistant.domain.learning.MemoryItem>())
            override suspend fun getConfirmedMemoryItems(): List<com.assistant.domain.learning.MemoryItem> = listOf(
                com.assistant.domain.learning.MemoryItem(
                    id = "mem-weak-1",
                    type = com.assistant.domain.learning.MemoryItemType.RECURRING_MISTAKE,
                    status = com.assistant.domain.learning.MemoryItemStatus.CONFIRMED,
                    content = "Struggles with distributed data consistency trade-offs",
                    createdAt = 1000L,
                    updatedAt = 1000L
                )
            )
            override suspend fun saveMemoryItem(item: com.assistant.domain.learning.MemoryItem) = item.id
            override suspend fun updateMemoryItemStatus(id: String, status: com.assistant.domain.learning.MemoryItemStatus) {}
            override suspend fun deleteMemoryItem(id: String) {}
            override suspend fun addMemoryEvidence(evidence: List<com.assistant.domain.learning.MemoryEvidence>) {}
            override suspend fun getEvidenceForMemoryItem(memoryItemId: String) = emptyList<com.assistant.domain.learning.MemoryEvidence>()
            override fun getReviewCardsFlow() = flowOf(emptyList<com.assistant.domain.learning.ReviewCard>())
            override suspend fun getDueReviewCards(nowMs: Long) = emptyList<com.assistant.domain.learning.ReviewCard>()
            override suspend fun saveReviewCard(card: com.assistant.domain.learning.ReviewCard) {}
            override suspend fun deleteReviewCard(id: String) {}
            override fun getExerciseAttemptsFlow() = flowOf(emptyList<com.assistant.domain.learning.ExerciseAttempt>())
            override suspend fun recordExerciseAttempt(attempt: com.assistant.domain.learning.ExerciseAttempt) {}
            override suspend fun getExerciseAttempts() = emptyList<com.assistant.domain.learning.ExerciseAttempt>()
            override suspend fun updateAssessmentFeedback(assessmentId: String, quality: com.assistant.domain.learning.EvidenceQuality) {}
            override suspend fun clearAll() {}
        }

        val engineWithProfile = InterviewEngine(
            sessionRepository = fakeSessionRepository,
            modelRepository = fakeModelRepository,
            generator = InterviewQuestionGenerator(
                llmEngine = fakeLlmEngine,
                profileSource = com.assistant.domain.learning.LearnedProfileSource(fakeLearningRepo)
            )
        )
        fakeLlmEngine.outputsQueue.add("How do you handle consistency in distributed transactions?")

        engineWithProfile.start(InterviewMode.TECHNICAL, "Distributed Systems", testPack)

        val fullPrompt = fakeLlmEngine.receivedRequests.first().messages.joinToString("\n") { "${it.role}: ${it.content}" }
        assertTrue("Must include user_profile section", fullPrompt.contains("<user_profile>"))
        assertTrue("Must include confirmed mistake", fullPrompt.contains("Struggles with distributed data consistency trade-offs"))
        assertTrue("Must include weakness probing guidance", fullPrompt.contains("probe those areas to help them improve (F7.7)"))
    }

    @Test
    fun testTopicSuggestionsTargetDueReviewCardsAndWeakestSkills() = runTest {
        val fakeLearningRepo = object : com.assistant.domain.learning.LearningRepository {
            override fun getSkillsFlow(): Flow<List<com.assistant.domain.learning.Skill>> = flowOf(
                listOf(
                    com.assistant.domain.learning.Skill(
                        id = "trade_off_analysis",
                        category = com.assistant.domain.learning.SkillCategory.INTERVIEW_CONTENT,
                        name = "Trade-off Analysis",
                        level = 1.9,
                        isProvisional = false,
                        sessionCount = 3
                    ),
                    com.assistant.domain.learning.Skill(
                        id = "provisional_skill",
                        category = com.assistant.domain.learning.SkillCategory.INTERVIEW_CONTENT,
                        name = "Provisional Skill",
                        level = null,
                        isProvisional = true,
                        sessionCount = 1
                    )
                )
            )
            override fun getSkill(id: String): Flow<com.assistant.domain.learning.Skill?> = flowOf(null)
            override suspend fun saveSkill(skill: com.assistant.domain.learning.Skill) {}
            override suspend fun recordObservations(observations: List<com.assistant.domain.learning.SkillObservation>) {}
            override suspend fun getObservationsForSkill(skillId: String) = emptyList<com.assistant.domain.learning.SkillObservation>()
            override suspend fun getAllObservations() = emptyList<com.assistant.domain.learning.SkillObservation>()
            override fun getMemoryItemsFlow() = flowOf(emptyList<com.assistant.domain.learning.MemoryItem>())
            override suspend fun getConfirmedMemoryItems(): List<com.assistant.domain.learning.MemoryItem> = emptyList()
            override suspend fun saveMemoryItem(item: com.assistant.domain.learning.MemoryItem) = item.id
            override suspend fun updateMemoryItemStatus(id: String, status: com.assistant.domain.learning.MemoryItemStatus) {}
            override suspend fun deleteMemoryItem(id: String) {}
            override suspend fun addMemoryEvidence(evidence: List<com.assistant.domain.learning.MemoryEvidence>) {}
            override suspend fun getEvidenceForMemoryItem(memoryItemId: String) = emptyList<com.assistant.domain.learning.MemoryEvidence>()
            override fun getReviewCardsFlow() = flowOf(emptyList<com.assistant.domain.learning.ReviewCard>())
            override suspend fun getDueReviewCards(nowMs: Long) = listOf(
                com.assistant.domain.learning.ReviewCard(
                    id = "rc-1",
                    skillId = "distributed_systems",
                    topic = "Consensus Protocols",
                    box = 1,
                    nextReviewDue = nowMs - 5000L
                )
            )
            override suspend fun saveReviewCard(card: com.assistant.domain.learning.ReviewCard) {}
            override suspend fun deleteReviewCard(id: String) {}
            override fun getExerciseAttemptsFlow() = flowOf(emptyList<com.assistant.domain.learning.ExerciseAttempt>())
            override suspend fun recordExerciseAttempt(attempt: com.assistant.domain.learning.ExerciseAttempt) {}
            override suspend fun getExerciseAttempts() = emptyList<com.assistant.domain.learning.ExerciseAttempt>()
            override suspend fun updateAssessmentFeedback(assessmentId: String, quality: com.assistant.domain.learning.EvidenceQuality) {}
            override suspend fun clearAll() {}
        }

        val topics = com.assistant.domain.learning.InterviewTopicSuggestions.suggest(
            fakeLearningRepo.getDueReviewCards(System.currentTimeMillis()),
            fakeLearningRepo.getSkillsFlow().first()
        )
        assertTrue("Must include consensus protocols from review card", topics.contains("Consensus Protocols"))
        assertTrue("Must include trade off analysis from weakest skill", topics.contains("Trade-off Analysis"))
        assertFalse("Must not include provisional skill", topics.contains("Provisional Skill"))
    }

    // --- P2.5 Task 2: interviewer styles (IS1, IS2) ---

    @Test
    fun testCommunicationCoachAllowsOnlyOneFollowUp() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, style = InterviewerStyle.COMMUNICATION_COACH)
            as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-followup-1")
        var snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 1") as DomainResult.Success).data
        assertEquals(1, snapshot.state.questions[0].followUpCount)

        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q1")
        snapshot = (engine.submitAnswer(started.session.id, testPack, "answer 2") as DomainResult.Success).data
        assertEquals(2, snapshot.state.questions.size)
    }

    @Test
    fun testPatientMentorNeverChallengesEvenWithChallengeModeOn() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(
            InterviewMode.TECHNICAL, "Databases", testPack, challengeModeEnabled = true, style = InterviewerStyle.PATIENT_MENTOR
        ) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add(decideJson("challenge"))
        fakeLlmEngine.outputsQueue.add("A gentler follow-up")
        val snapshot = (engine.submitAnswer(started.session.id, testPack, "answer") as DomainResult.Success).data

        assertFalse(snapshot.state.questions[0].challengeUsed)
        assertEquals(1, snapshot.state.questions[0].followUpCount)
        // The Decide prompt was told challenges are not available.
        val decidePrompt = fakeLlmEngine.receivedRequests[1].messages.first().content
        assertTrue(decidePrompt.contains("Not available: challenge mode is off"))
    }

    @Test
    fun testStyleTextGoesToQuestionPromptsOnlyAsCoachingPolicy() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, style = InterviewerStyle.STRICT_INTERVIEWER)
            as DomainResult.Success).data
        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q1")
        engine.submitAnswer(started.session.id, testPack, "answer")

        val policy = com.assistant.domain.interview.InterviewStylePrompts.policyFor(InterviewerStyle.STRICT_INTERVIEWER)
        val (firstQuestion, decide, nextQuestion) = fakeLlmEngine.receivedRequests
        assertTrue(firstQuestion.messages.last().content.contains("<coaching_policy>\n$policy"))
        assertTrue(nextQuestion.messages.last().content.contains(policy))
        assertFalse(decide.messages.any { it.content.contains(policy) })
        assertEquals(InterviewerStyle.STRICT_INTERVIEWER, started.state.style)
    }

    @Test
    fun testOneHintPerQuestionOnlyForStylesThatAllowIt() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val mentor = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, style = InterviewerStyle.PATIENT_MENTOR)
            as DomainResult.Success).data
        fakeLlmEngine.outputsQueue.add("Think about how lookups scale.")
        val hinted = (engine.requestHint(mentor.session.id) as DomainResult.Success).data
        assertEquals("Think about how lookups scale.", hinted.state.currentQuestion!!.hintText)
        assertEquals("Hint", fakeSessionRepository.turns[mentor.session.id]!!.last().sourceLabel)
        assertTrue(engine.requestHint(mentor.session.id) is DomainResult.Failure)

        fakeLlmEngine.outputsQueue.add("Q0")
        val strict = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack, style = InterviewerStyle.STRICT_INTERVIEWER)
            as DomainResult.Success).data
        assertTrue(engine.requestHint(strict.session.id) is DomainResult.Failure)
        val unstyled = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data
        assertTrue(engine.requestHint(unstyled.session.id) is DomainResult.Failure)
    }

    @Test
    fun testInterviewsSavedBeforeStylesDecodeWithoutOne() {
        val legacy = """{"mode":"TECHNICAL","topic":"Databases","packId":"p","packVersion":"1","questions":[{"index":0,"questionText":"Q","questionTurnId":"t"}]}"""
        val state = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(InterviewState.serializer(), legacy)
        assertEquals(null, state.style)
        assertEquals(2, followUpBudgetRemaining(state.style, state.questions[0]))
        assertTrue(challengeAllowed(state.style, true, state.questions[0]))
        assertFalse(hintAllowed(state.style, state.questions[0]))
    }

    // --- P2.5 Tasks 3, 5, 6: stages, loops, carry-over, deep-dive probes ---

    private val allPacks = listOf(
        "pack-technical-interview", "pack-system-design-interview", "pack-senior-engineer-interview", "pack-leadership-communication"
    ).associateWith { testPack.copy(id = it, name = it) }

    private val storedAssessments = mutableListOf<com.assistant.domain.evaluation.AssessmentRecord>()

    private fun loopEngine() = InterviewEngine(
        sessionRepository = fakeSessionRepository,
        modelRepository = fakeModelRepository,
        generator = InterviewQuestionGenerator(
            llmEngine = fakeLlmEngine,
            evaluationRepository = object : com.assistant.domain.evaluation.EvaluationRepository {
            override suspend fun saveAssessment(record: com.assistant.domain.evaluation.AssessmentRecord, recordingId: String?, sessionId: String?) =
                DomainResult.Success(Unit).also { storedAssessments += record }
            override suspend fun getAssessment(id: String) = storedAssessments.firstOrNull { it.id == id }
            override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<com.assistant.domain.evaluation.AssessmentRecord>()
            override fun observeAssessmentsForRecording(recordingId: String) = flowOf(emptyList<com.assistant.domain.evaluation.AssessmentRecord>())
            override suspend fun getAssessmentsForTurn(turnId: String) = storedAssessments.filter { it.turnId == turnId }
            override fun observeAssessmentsForTurn(turnId: String) = flowOf(emptyList<com.assistant.domain.evaluation.AssessmentRecord>())
            override suspend fun deleteAssessment(id: String) = DomainResult.Success(Unit)
        }
        ),
        coachingPackRepository = object : com.assistant.domain.evaluation.CoachingPackRepository {
            override fun getInstalledPacks() = flowOf(allPacks.values.toList())
            override suspend fun getPack(id: String, version: String?) = allPacks[id]
            override fun getActivePack() = flowOf<CoachingPack?>(null)
            override suspend fun setActivePack(id: String, version: String) = DomainResult.Success(Unit)
            override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> = DomainResult.Failure("unused")
            override suspend fun deletePack(id: String, version: String) = DomainResult.Success(Unit)
        }
    )

    private fun contentAssessment(turnId: String, vararg bands: Pair<String, Int>) = com.assistant.domain.evaluation.AssessmentRecord(
        id = "a-$turnId", turnId = turnId, kind = com.assistant.domain.evaluation.AssessmentKind.CONTENT,
        rubricId = "r", rubricVersion = "1", packId = "p", packVersion = "1", promptVersion = "1", modelId = "m",
        samplingParameters = "{}", evidence = emptyList(), confidence = com.assistant.domain.evaluation.AssessmentConfidence.MEDIUM,
        report = com.assistant.domain.evaluation.EvaluationReport(
            dimensions = bands.map { (k, b) -> com.assistant.domain.evaluation.DimensionScore(k, b, listOf("q")) }, notAssessable = emptyList()
        ),
        createdAtMs = 1L
    )

    @Test
    fun testLoopRunsStagesInOrderAndReportsEachEndedStage() = runTest {
        val engine = loopEngine()
        val loop = LoopCatalog.SOFTWARE_ENGINEER
        fakeLlmEngine.outputsQueue.add("Tell me about yourself.")
        var snap = (engine.startLoop(loop, "backend in Kotlin") as DomainResult.Success).data
        assertEquals("loop_software_engineer", snap.session.mode)
        assertEquals(5, snap.state.stages.size)
        assertEquals(InterviewMode.BEHAVIOURAL, snap.state.mode)
        assertEquals("Introducing yourself and your recent work in backend in Kotlin", snap.state.topic)
        assertEquals("pack-leadership-communication", snap.state.packId)

        val endedStages = mutableListOf<Int?>()
        for (i in 1 until loop.questionCount) {
            fakeLlmEngine.outputsQueue.add(decideJson("next"))
            fakeLlmEngine.outputsQueue.add("Question $i")
            snap = (engine.submitAnswer(snap.session.id, testPack, "answer $i") as DomainResult.Success).data
            endedStages += snap.endedStageIndex
            assertEquals(i, snap.state.stageIndex)
            assertEquals(i, snap.state.questions.last().stageIndex)
            assertEquals(loop.stages[i].mode, snap.state.mode)
            assertEquals(loop.stages[i].packId, snap.state.packId)
        }
        assertEquals(listOf(0, 1, 2, 3), endedStages)

        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        snap = (engine.submitAnswer(snap.session.id, testPack, "last answer") as DomainResult.Success).data
        assertEquals(InterviewPhase.COMPLETED, snap.state.phase)
        assertEquals(4, snap.endedStageIndex)
    }

    @Test
    fun testStageKindsShapeTheOpeningQuestionPrompt() = runTest {
        val engine = loopEngine()
        fakeLlmEngine.outputsQueue.add("Q0")
        var snap = (engine.startLoop(LoopCatalog.SOFTWARE_ENGINEER, "payments") as DomainResult.Success).data
        repeat(2) {
            fakeLlmEngine.outputsQueue.add(decideJson("next"))
            fakeLlmEngine.outputsQueue.add("Q")
            snap = (engine.submitAnswer(snap.session.id, testPack, "answer") as DomainResult.Success).data
        }
        // Stage 3 is the coding discussion.
        assertEquals(StageKind.CODING, snap.state.currentStage.kind)
        assertTrue(fakeLlmEngine.receivedRequests.last().messages.last().content.contains("Code is never run"))
        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q")
        engine.submitAnswer(snap.session.id, testPack, "answer")
        assertTrue(fakeLlmEngine.receivedRequests.last().messages.last().content.contains("system design problem"))
    }

    @Test
    fun testCarryOverNoteComesFromStoredEarlierAssessmentsOnly() = runTest {
        val engine = loopEngine()
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.startLoop(LoopCatalog.SOFTWARE_ENGINEER, "payments") as DomainResult.Success).data
        storedAssessments += contentAssessment(started.state.questions[0].questionTurnId, "depth" to 2, "completeness" to 4)

        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q1")
        engine.submitAnswer(started.session.id, testPack, "answer")

        val prompt = fakeLlmEngine.receivedRequests.last().messages.last().content
        assertTrue(prompt.contains("<earlier_stages>"))
        assertTrue(prompt.contains("depth (2.0 of 5)"))
        assertFalse(prompt.contains("completeness"))
        // The first stage has no note.
        assertFalse(fakeLlmEngine.receivedRequests.first().messages.last().content.contains("<earlier_stages>"))
    }

    @Test
    fun testDeepDiveProbesInFixedOrderWithoutDecide() = runTest {
        val engine = loopEngine()
        fakeLlmEngine.outputsQueue.add("Pick a project and describe its context.")
        var snap = (engine.startLoop(LoopCatalog.SENIOR_LEAD, "fintech") as DomainResult.Success).data
        assertEquals(listOf(DeepDiveProbe.CONTEXT), snap.state.currentQuestion!!.probesCovered)

        val probesInOrder = listOf(DeepDiveProbe.ROLE, DeepDiveProbe.DECISIONS, DeepDiveProbe.RESULT, DeepDiveProbe.CHANGE)
        probesInOrder.forEachIndexed { i, probe ->
            fakeLlmEngine.outputsQueue.add("probe $i") // no Decide output queued: none is asked
            val before = fakeLlmEngine.receivedRequests.size
            snap = (engine.submitAnswer(snap.session.id, testPack, "answer $i") as DomainResult.Success).data
            assertEquals(before + 1, fakeLlmEngine.receivedRequests.size)
            assertTrue(fakeLlmEngine.receivedRequests.last().messages.last().content.contains(probe.instruction))
            assertEquals(probe, snap.state.currentQuestion!!.probesCovered.last())
            assertEquals(0, snap.state.stageIndex)
        }
        // All probes covered: the next answer ends the stage and opens system design.
        fakeLlmEngine.outputsQueue.add("Design a ledger.")
        snap = (engine.submitAnswer(snap.session.id, testPack, "final") as DomainResult.Success).data
        assertEquals(0, snap.endedStageIndex)
        assertEquals(StageKind.SYSTEM_DESIGN, snap.state.currentStage.kind)
        assertEquals(5, snap.justClosedQuestion!!.answerTexts.size)
    }

    @Test
    fun testLoopResumesAtTheSameStageAndQuestion() = runTest {
        val engine = loopEngine()
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.startLoop(LoopCatalog.SOFTWARE_ENGINEER, "payments") as DomainResult.Success).data
        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q1")
        engine.submitAnswer(started.session.id, testPack, "answer")

        // A new engine instance stands in for the app being killed and reopened.
        val resumed = (loopEngine().resume(started.session.id) as DomainResult.Success).data
        assertEquals(1, resumed.state.stageIndex)
        assertEquals("Q1", resumed.state.currentQuestion!!.questionText)
        assertTrue(loopEngine().isAwaitingAnswer(resumed.session))
    }

    @Test
    fun testALoopNeedsItsPacksAndAFocus() = runTest {
        assertTrue(engine.startLoop(LoopCatalog.SENIOR_LEAD, "fintech") is DomainResult.Failure) // no pack repository
        assertTrue(loopEngine().startLoop(LoopCatalog.SENIOR_LEAD, "  ") is DomainResult.Failure)
    }

    @Test
    fun testASpokenAnswerKeepsItsRecordingOnTheQuestion() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data
        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("Q0-f")
        engine.submitAnswer(started.session.id, testPack, "spoken answer", recordingId = "rec-1")
        fakeLlmEngine.outputsQueue.add(decideJson("next"))
        fakeLlmEngine.outputsQueue.add("Q1")
        val snap = (engine.submitAnswer(started.session.id, testPack, "typed answer") as DomainResult.Success).data
        assertEquals(listOf("rec-1"), snap.justClosedQuestion!!.answerRecordingIds)
    }

    @Test
    fun aFailedNextStepLeavesTheSessionAsItWasSoTheAnswerCanBeResent() = runTest {
        fakeLlmEngine.outputsQueue.add("What is a database index?")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data
        val stateBefore = fakeSessionRepository.sessions.getValue(started.session.id).stateJson

        fakeLlmEngine.outputsQueue.add(decideJson("follow_up"))
        fakeLlmEngine.outputsQueue.add("   ") // blank follow-up, then blank again on the retry
        fakeLlmEngine.outputsQueue.add("")

        val result = engine.submitAnswer(started.session.id, testPack, "An index speeds up lookups.")

        assertTrue(result is DomainResult.Failure)
        assertEquals(stateBefore, fakeSessionRepository.sessions.getValue(started.session.id).stateJson)
        assertEquals(1, fakeSessionRepository.turns.getValue(started.session.id).size)
    }

    @Test
    fun anInvalidQuestionIsRetriedOnceAndThenStored() = runTest {
        fakeLlmEngine.outputsQueue.add("You seem nervous. What is an index?")
        fakeLlmEngine.outputsQueue.add("What is a database index?")

        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data

        assertEquals("What is a database index?", started.state.questions[0].questionText)
    }

    @Test
    fun aFirstQuestionThatStaysInvalidSavesNoSession() = runTest {
        fakeLlmEngine.outputsQueue.add("")
        fakeLlmEngine.outputsQueue.add("")

        val result = engine.start(InterviewMode.TECHNICAL, "Databases", testPack)

        assertTrue(result is DomainResult.Failure)
        assertTrue(fakeSessionRepository.sessions.isEmpty())
    }

    @Test
    fun decideThatStaysInvalidMovesOnAndIsRecorded() = runTest {
        fakeLlmEngine.outputsQueue.add("Q0")
        val started = (engine.start(InterviewMode.TECHNICAL, "Databases", testPack) as DomainResult.Success).data

        fakeLlmEngine.outputsQueue.add("not json")
        fakeLlmEngine.outputsQueue.add("""{"action":"maybe","reason":"x"}""")
        fakeLlmEngine.outputsQueue.add("Q1")

        val snapshot = (engine.submitAnswer(started.session.id, testPack, "An answer.") as DomainResult.Success).data

        assertEquals(2, snapshot.state.questions.size)
        assertEquals(1, snapshot.state.questions[0].decideFallbacks)
    }

    @Test
    fun decideRepliesAreParsedStrictly() {
        assertEquals(DecideAction.FOLLOW_UP, InterviewQuestionGenerator.parseDecide(decideJson("follow_up")))
        assertEquals(DecideAction.NEXT, InterviewQuestionGenerator.parseDecide("""{"action":"next","reason":"ok"}"""))
        assertNull(InterviewQuestionGenerator.parseDecide("""{"action":"FOLLOW_UP","reason":"x"}"""))
        assertNull(InterviewQuestionGenerator.parseDecide("""{"action":"next","reason":"x","extra":1}"""))
        assertNull(InterviewQuestionGenerator.parseDecide("follow_up"))
    }
}
