package com.assistant.domain.session

import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.retrieval.RetrieveEvidenceUseCase
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.EmbeddingEngine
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
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.prompt.PromptBuilder
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SessionOrchestratorTest {

    private lateinit var fakeSessionRepo: FakeSessionRepository
    private lateinit var fakeProfileRepo: FakeUserProfileRepository
    private lateinit var fakeLlmEngine: FakeStreamingLlmEngine
    private lateinit var orchestrator: SessionOrchestrator

    class FakeSessionRepository : SessionRepository {
        val sessions = mutableMapOf<String, Session>()
        val turns = mutableMapOf<String, MutableList<Turn>>()
        private val sessionsFlow = MutableStateFlow<List<Session>>(emptyList())
        private val turnsFlows = mutableMapOf<String, MutableStateFlow<List<Turn>>>()

        override fun getAllSessions(): Flow<List<Session>> = sessionsFlow

        override fun getTurnsForSession(sessionId: String): Flow<List<Turn>> {
            return turnsFlows.getOrPut(sessionId) { MutableStateFlow(turns[sessionId] ?: emptyList()) }
        }

        override suspend fun getSession(id: String): Session? = sessions[id]
        override suspend fun getTurn(id: String): Turn? = turns.values.flatten().firstOrNull { it.id == id }

        override suspend fun saveSession(session: Session) {
            sessions[session.id] = session
            sessionsFlow.value = sessions.values.toList()
        }

        override suspend fun saveTurn(turn: Turn) {
            val list = turns.getOrPut(turn.sessionId) { mutableListOf() }
            val existingIndex = list.indexOfFirst { it.id == turn.id }
            if (existingIndex >= 0) {
                list[existingIndex] = turn
            } else {
                list.add(turn)
            }
            turnsFlows.getOrPut(turn.sessionId) { MutableStateFlow(emptyList()) }.value = list.toList()
        }

        override suspend fun deleteTurn(id: String) {
            turns.forEach { (sessionId, list) ->
                list.removeAll { it.id == id }
                turnsFlows[sessionId]?.value = list.toList()
            }
        }

        override suspend fun deleteSession(id: String) {
            sessions.remove(id)
            turns.remove(id)
            sessionsFlow.value = sessions.values.toList()
            turnsFlows.remove(id)
        }

        override suspend fun clearAll() {
            sessions.clear()
            turns.clear()
            sessionsFlow.value = emptyList()
            turnsFlows.clear()
        }
    }

    class FakeUserProfileRepository : UserProfileRepository {
        private var currentProfile: UserProfile? = null
        private val profileFlow = MutableStateFlow<UserProfile?>(null)

        override fun getProfileFlow(): Flow<UserProfile?> = profileFlow
        override suspend fun getProfile(): UserProfile? = currentProfile

        override suspend fun saveProfile(profile: UserProfile) {
            currentProfile = profile
            profileFlow.value = profile
        }

        override suspend fun clearAll() {
            currentProfile = null
            profileFlow.value = null
        }
    }

    class FakeStreamingLlmEngine(
        var tokensToEmit: List<String> = listOf("Caching ", "stores ", "frequently ", "accessed ", "data.")
    ) : LlmEngine {
        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()

        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            _state.value = EngineState.Ready(model.id)
            return LoadResult.Success(model.id)
        }

        override fun generate(request: GenerationRequest): Flow<Token> = flow {
            for (i in tokensToEmit.indices) {
                val isLast = (i == tokensToEmit.size - 1)
                emit(Token(text = tokensToEmit[i], index = i, isFinished = isLast))
            }
        }

        override suspend fun unload() {
            _state.value = EngineState.Unloaded
        }
    }

    @Before
    fun setUp() {
        fakeSessionRepo = FakeSessionRepository()
        fakeProfileRepo = FakeUserProfileRepository()
        fakeLlmEngine = FakeStreamingLlmEngine()

        orchestrator = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = fakeProfileRepo,
            residencyManager = null, // tested without residency manager here
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder()
        )
    }

    @Test
    fun testRepliesStreamWhenChatRunsThroughARealResidencyManager() = runBlocking {
        // A real manager runs the model call in its own coroutine context; emitting a token from
        // inside it must not break the reply flow (found on a tablet, 2026-12-09).
        val chatModel = InstalledModel(
            id = "chat-1", role = ModelRole.CHAT, runtime = "litert-lm", displayName = "Chat",
            fileName = "chat.bin", path = "/models/chat.bin", sizeBytes = 1_000L, sha256 = "x",
            status = ModelStatus.INSTALLED, license = "test"
        )
        val managedChat = object : com.assistant.domain.residency.ManagedEngine {
            override val role = ModelRole.CHAT
            override var isLoaded = false
            override var loadedModel: InstalledModel? = null
            override suspend fun load(model: InstalledModel): LoadResult {
                isLoaded = true; loadedModel = model; return LoadResult.Success(model.id)
            }
            override suspend fun unload() { isLoaded = false; loadedModel = null }
        }
        val manager = com.assistant.domain.residency.ModelResidencyManager(
            deviceProfile = com.assistant.domain.residency.DeviceProfile(totalRamMb = 8192),
            modelResolver = object : com.assistant.domain.residency.ModelResolver {
                override suspend fun getActiveModel(role: ModelRole) = chatModel.takeIf { it.role == role }
            },
            engines = mapOf(ModelRole.CHAT to managedChat)
        )
        val withManager = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = fakeProfileRepo,
            residencyManager = manager,
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder()
        )
        val session = withManager.createSession()

        val events = withManager.sendMessage(session, "What is caching?").toList()

        assertEquals(5, events.filterIsInstance<ChatStreamEvent.Token>().size)
        assertEquals(1, events.filterIsInstance<ChatStreamEvent.Finished>().size)
        assertTrue(events.none { it is ChatStreamEvent.Error })
    }

    @Test
    fun testSendMessagePersistsUserTurnAndStreamsReply() = runBlocking {
        val session = orchestrator.createSession()

        val events = mutableListOf<ChatStreamEvent>()
        orchestrator.sendMessage(session, "What is caching?").collect { event ->
            events.add(event)
        }

        // Verify tokens were received
        val tokenEvents = events.filterIsInstance<ChatStreamEvent.Token>()
        assertEquals(5, tokenEvents.size)
        assertEquals("Caching stores frequently accessed data.", tokenEvents.last().fullText)

        // Verify Finished event was received
        val finishedEvents = events.filterIsInstance<ChatStreamEvent.Finished>()
        assertEquals(1, finishedEvents.size)
        assertEquals("Model knowledge", finishedEvents.first().sourceLabel)

        // Verify turns in repository
        val storedTurns = fakeSessionRepo.getTurnsForSession(session.id).first()
        assertEquals(2, storedTurns.size)

        // Turn 0: User
        assertEquals(0, storedTurns[0].turnIndex)
        assertEquals(TurnRole.USER, storedTurns[0].role)
        assertEquals("What is caching?", storedTurns[0].text)

        // Turn 1: Assistant
        assertEquals(1, storedTurns[1].turnIndex)
        assertEquals(TurnRole.ASSISTANT, storedTurns[1].role)
        assertEquals("Caching stores frequently accessed data.", storedTurns[1].text)
        assertEquals("Model knowledge", storedTurns[1].sourceLabel)

        // Verify debug prompt was captured
        assertNotNull(orchestrator.lastAssembledDebugPrompt)
        assertTrue(orchestrator.lastAssembledDebugPrompt!!.contains("What is caching?"))
    }

    @Test
    fun testCancellationMidGenerationPersistsPartialTurn() = runBlocking {
        val session = orchestrator.createSession()

        // Collect only 2 tokens then cancel collection
        try {
            orchestrator.sendMessage(session, "Explain Redis").take(2).collect {}
        } catch (e: Exception) {
            // CancellationException expected from take()
        }

        // Verify turns in repository
        val storedTurns = fakeSessionRepo.getTurnsForSession(session.id).first()
        assertEquals("User turn and partial assistant turn should be persisted", 2, storedTurns.size)

        // User turn
        assertEquals(TurnRole.USER, storedTurns[0].role)
        assertEquals("Explain Redis", storedTurns[0].text)

        // Partial assistant turn
        assertEquals(TurnRole.ASSISTANT, storedTurns[1].role)
        assertEquals("Caching stores ", storedTurns[1].text)
        assertEquals("Model knowledge", storedTurns[1].sourceLabel)
    }

    @Test
    fun testSequentialMultiTurnMaintainsChronologicalIndices() = runBlocking {
        val session = orchestrator.createSession()

        // First exchange
        orchestrator.sendMessage(session, "Question 1").collect {}

        // Second exchange
        fakeLlmEngine.tokensToEmit = listOf("Answer ", "2.")
        orchestrator.sendMessage(session, "Question 2").collect {}

        val turns = fakeSessionRepo.getTurnsForSession(session.id).first()
        assertEquals(4, turns.size)
        assertEquals(0, turns[0].turnIndex)
        assertEquals("Question 1", turns[0].text)
        assertEquals(1, turns[1].turnIndex)
        assertEquals(TurnRole.ASSISTANT, turns[1].role)
        assertEquals(2, turns[2].turnIndex)
        assertEquals("Question 2", turns[2].text)
        assertEquals(3, turns[3].turnIndex)
        assertEquals("Answer 2.", turns[3].text)
    }

    @Test
    fun testRetryLastTurnDeletesAssistantTurnAndRegenerates() = runBlocking {
        val session = orchestrator.createSession()

        // Send initial message
        orchestrator.sendMessage(session, "Why is concurrency hard?").collect {}

        var turns = fakeSessionRepo.getTurnsForSession(session.id).first()
        assertEquals(2, turns.size)
        assertEquals("Caching stores frequently accessed data.", turns[1].text)

        // Retry with new tokens from engine
        fakeLlmEngine.tokensToEmit = listOf("Concurrency is hard ", "because of race conditions.")
        orchestrator.retryLastTurn(session).collect {}

        turns = fakeSessionRepo.getTurnsForSession(session.id).first()
        assertEquals(2, turns.size)
        assertEquals("Why is concurrency hard?", turns[0].text)
        assertEquals("Concurrency is hard because of race conditions.", turns[1].text)
    }

    @Test
    fun testPrunedTurnsTriggerRunningSummaryPersistence() = runBlocking {
        val session = orchestrator.createSession()

        // Populate session with many long turns to trigger history pruning under tight context
        val longTurnText = "This is a detailed technical discussion about distributed consensus algorithms like Raft and Paxos. ".repeat(10)
        for (i in 0 until 6) {
            val role = if (i % 2 == 0) TurnRole.USER else TurnRole.ASSISTANT
            fakeSessionRepo.saveTurn(
                Turn(
                    id = "turn-$i",
                    sessionId = session.id,
                    turnIndex = i,
                    role = role,
                    text = "Turn $i: $longTurnText",
                    createdAt = System.currentTimeMillis() + i
                )
            )
        }

        // Send a message with contextTokens = 1024 (history budget ~300 tokens)
        orchestrator.sendMessage(session, "Next question", contextTokens = 1024).collect {}

        val updatedSession = fakeSessionRepo.getSession(session.id)
        assertNotNull(updatedSession)
        assertNotNull(updatedSession!!.summary)
        assertTrue(updatedSession.summary!!.contains("User asked") || updatedSession.summary!!.contains("Key point"))
    }

    // --- M7 Task 5: retrieval wired into the prompt, citation verification ---

    private val fakeEmbeddingModel = InstalledModel(
        id = "bge-small", role = ModelRole.EMBEDDING, runtime = "llama.cpp", displayName = "bge-small",
        fileName = "bge-small.gguf", path = "/models/bge-small.gguf", sizeBytes = 1, sha256 = "x",
        status = ModelStatus.INSTALLED, license = "MIT"
    )

    private class FakeEmbeddingEngineForOrchestrator : EmbeddingEngine {
        override val dimensions: Int = 2
        override suspend fun load(model: InstalledModel): LoadResult = LoadResult.Success(model.id)
        override suspend fun embed(texts: List<String>): List<FloatArray> = texts.map { floatArrayOf(1f, 0f) }
        override suspend fun unload() {}
    }

    private class FakeModelRepositoryForOrchestrator(private val models: List<InstalledModel>) : ModelRepository {
        override fun getInstalledModels(): Flow<List<InstalledModel>> = kotlinx.coroutines.flow.flowOf(models)
        override suspend fun getInstalledModel(id: String): InstalledModel? = models.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> = models.filter { it.role == role }
        override fun getCatalog(): Flow<List<CatalogModel>> = kotlinx.coroutines.flow.flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit) =
            DomainResult.Failure("not supported in fake")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File) =
            DomainResult.Failure("not supported in fake")
        override suspend fun getStorageStats() = com.assistant.domain.model.StorageStats(0, 0, 0)
    }

    private class FakeKnowledgeRepositoryForOrchestrator(
        private val allChunks: List<com.assistant.domain.knowledge.EmbeddedChunk>
    ) : com.assistant.domain.knowledge.KnowledgeRepository {
        override fun observeDocuments() = kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.knowledge.KnowledgeDocument>())
        override suspend fun getDocument(id: String) = null
        override suspend fun saveDocument(document: com.assistant.domain.knowledge.KnowledgeDocument) {}
        override suspend fun updateStatus(id: String, status: com.assistant.domain.knowledge.DocumentStatus, failureReason: String?) {}
        override suspend fun saveAnalysis(id: String, metadata: com.assistant.domain.knowledge.DocumentMetadata, quality: com.assistant.domain.knowledge.DocumentQuality) {}
        override suspend fun getChunks(documentId: String) = allChunks.filter { it.chunk.documentId == documentId }
        override suspend fun getRetrievalCandidates() = (allChunks).map { com.assistant.domain.knowledge.RetrievalCandidate(it, "Doc", com.assistant.domain.knowledge.DocumentStatus.READY) }
        override suspend fun getChunkEmbeddingModelIds() = emptyMap<String, Set<String>>()
        override suspend fun saveChunks(chunks: List<com.assistant.domain.knowledge.EmbeddedChunk>) {}
        override suspend fun clearChunks(documentId: String) {}
        override suspend fun deleteDocument(id: String) {}
    }

    private fun buildRetrieveEvidenceUseCase(matchingChunkText: String): RetrieveEvidenceUseCase {
        val chunk = DocumentChunk("doc-1", 0, "Indexing", null, matchingChunkText)
        return RetrieveEvidenceUseCase(
            knowledgeRepository = FakeKnowledgeRepositoryForOrchestrator(
                listOf(com.assistant.domain.knowledge.EmbeddedChunk(chunk, floatArrayOf(1f, 0f), "bge-small"))
            ),
            embeddingEngine = FakeEmbeddingEngineForOrchestrator(),
            modelRepository = FakeModelRepositoryForOrchestrator(listOf(fakeEmbeddingModel)),
            config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.5f)
        )
    }

    @Test
    fun testValidCitationOfRetrievedEvidenceLabelsFromLibrary() = runBlocking {
        fakeLlmEngine.tokensToEmit = listOf("Indexes speed up reads ", "[S1].")
        val orchestratorWithRetrieval = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = fakeProfileRepo,
            residencyManager = null,
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder(),
            retrieveEvidenceUseCase = buildRetrieveEvidenceUseCase("a database index speeds up reads")
        )
        val session = orchestratorWithRetrieval.createSession()

        val events = mutableListOf<ChatStreamEvent>()
        orchestratorWithRetrieval.sendMessage(session, "What does a database index do?").collect { events.add(it) }

        val finished = events.filterIsInstance<ChatStreamEvent.Finished>().first()
        assertEquals("From your library", finished.sourceLabel)
        assertTrue(finished.assistantTurn.text.contains("[S1]"))
        assertTrue(orchestratorWithRetrieval.lastAssembledDebugPrompt!!.contains("retrieved_evidence"))
        assertEquals(1, finished.citedChunks.size)
        assertEquals("a database index speeds up reads", finished.citedChunks[1]?.text)
    }

    @Test
    fun testFabricatedCitationIsStrippedAndLabelsModelKnowledge() = runBlocking {
        fakeLlmEngine.tokensToEmit = listOf("A fabricated claim ", "[S9].")
        val orchestratorWithRetrieval = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = fakeProfileRepo,
            residencyManager = null,
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder(),
            retrieveEvidenceUseCase = buildRetrieveEvidenceUseCase("a database index speeds up reads")
        )
        val session = orchestratorWithRetrieval.createSession()

        val events = mutableListOf<ChatStreamEvent>()
        orchestratorWithRetrieval.sendMessage(session, "What does a database index do?").collect { events.add(it) }

        val finished = events.filterIsInstance<ChatStreamEvent.Finished>().first()
        assertEquals("Model knowledge", finished.sourceLabel)
        assertTrue("[S9]" !in finished.assistantTurn.text)
    }

    @Test
    fun testActiveCoachingPackInstructionsInjectedIntoPrompt() = runBlocking {
        val fakePackRepo = object : CoachingPackRepository {
            override fun getInstalledPacks(): Flow<List<CoachingPack>> = flowOf(listOf(BuiltInPacks.COMMUNICATION_MASTERY_PACK))
            override suspend fun getPack(id: String, version: String?): CoachingPack? = BuiltInPacks.COMMUNICATION_MASTERY_PACK
            override fun getActivePack(): Flow<CoachingPack?> = flowOf(BuiltInPacks.COMMUNICATION_MASTERY_PACK)
            override suspend fun setActivePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> = DomainResult.Success(BuiltInPacks.COMMUNICATION_MASTERY_PACK)
            override suspend fun deletePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
        }

        val orchestratorWithPack = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = fakeProfileRepo,
            residencyManager = null,
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder(),
            coachingPackRepository = fakePackRepo
        )
        val session = orchestratorWithPack.createSession()
        orchestratorWithPack.sendMessage(session, "Hello coach").collect {}

        val debugPrompt = orchestratorWithPack.lastAssembledDebugPrompt
        assertNotNull(debugPrompt)
        assertTrue(debugPrompt!!.contains("<coaching_policy>"))
        assertTrue(debugPrompt.contains("Evaluate the speaker's response across the ten core communication dimensions"))
    }

    @Test
    fun testLearnedProfileInjectedIntoPrompt() = runBlocking {
        val fakeLearningRepo = object : com.assistant.domain.learning.LearningRepository {
            override fun getSkillsFlow(): Flow<List<com.assistant.domain.learning.Skill>> = flowOf(
                listOf(
                    com.assistant.domain.learning.Skill(
                        id = "clarity",
                        category = com.assistant.domain.learning.SkillCategory.COMMUNICATION,
                        name = "Clarity",
                        level = 4.2,
                        isProvisional = false,
                        sessionCount = 3
                    )
                )
            )
            override fun getSkill(id: String) = flowOf<com.assistant.domain.learning.Skill?>(null)
            override suspend fun saveSkill(skill: com.assistant.domain.learning.Skill) {}
            override suspend fun recordObservations(observations: List<com.assistant.domain.learning.SkillObservation>) {}
            override suspend fun getObservationsForSkill(skillId: String) = emptyList<com.assistant.domain.learning.SkillObservation>()
            override suspend fun getAllObservations() = emptyList<com.assistant.domain.learning.SkillObservation>()
            override fun getMemoryItemsFlow() = flowOf(emptyList<com.assistant.domain.learning.MemoryItem>())
            override suspend fun getConfirmedMemoryItems(): List<com.assistant.domain.learning.MemoryItem> = listOf(
                com.assistant.domain.learning.MemoryItem(
                    id = "mem-1",
                    type = com.assistant.domain.learning.MemoryItemType.GOAL,
                    status = com.assistant.domain.learning.MemoryItemStatus.CONFIRMED,
                    content = "Transition to Engineering Management",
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
            override suspend fun dismissSkill(skillId: String, nowMs: Long) {}
            override suspend fun restoreSkill(skillId: String) {}
            override suspend fun clearAll() {}
        }

        val orchestratorWithLearning = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = fakeProfileRepo,
            residencyManager = null,
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder(),
            profileSource = com.assistant.domain.learning.LearnedProfileSource(fakeLearningRepo)
        )
        val session = orchestratorWithLearning.createSession()
        orchestratorWithLearning.sendMessage(session, "Can you review my communication?").collect {}

        val debugPrompt = orchestratorWithLearning.lastAssembledDebugPrompt
        assertNotNull(debugPrompt)
        assertTrue("Must include user_profile section", debugPrompt!!.contains("<user_profile>"))
        assertTrue("Must include confirmed goal", debugPrompt.contains("Transition to Engineering Management"))
        assertTrue("Must include established skill", debugPrompt.contains("Clarity: level 4.2/5.0"))
    }

    @Test
    fun testRejectedMemoryItemIsExcludedFromPrompt() = runBlocking {
        val fakeLearningRepo = object : com.assistant.domain.learning.LearningRepository {
            override fun getSkillsFlow(): Flow<List<com.assistant.domain.learning.Skill>> = flowOf(emptyList())
            override fun getSkill(id: String) = flowOf<com.assistant.domain.learning.Skill?>(null)
            override suspend fun saveSkill(skill: com.assistant.domain.learning.Skill) {}
            override suspend fun recordObservations(observations: List<com.assistant.domain.learning.SkillObservation>) {}
            override suspend fun getObservationsForSkill(skillId: String) = emptyList<com.assistant.domain.learning.SkillObservation>()
            override suspend fun getAllObservations() = emptyList<com.assistant.domain.learning.SkillObservation>()
            override fun getMemoryItemsFlow() = flowOf(emptyList<com.assistant.domain.learning.MemoryItem>())
            // Item was rejected, so getConfirmedMemoryItems returns emptyList()
            override suspend fun getConfirmedMemoryItems(): List<com.assistant.domain.learning.MemoryItem> = emptyList()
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
            override suspend fun dismissSkill(skillId: String, nowMs: Long) {}
            override suspend fun restoreSkill(skillId: String) {}
            override suspend fun clearAll() {}
        }

        val orchestratorWithLearning = SessionOrchestrator(
            sessionRepository = fakeSessionRepo,
            profileRepository = null,
            residencyManager = null,
            llmEngine = fakeLlmEngine,
            promptBuilder = PromptBuilder(),
            profileSource = com.assistant.domain.learning.LearnedProfileSource(fakeLearningRepo)
        )
        val session = orchestratorWithLearning.createSession()
        orchestratorWithLearning.sendMessage(session, "Hello coach").collect {}

        val debugPrompt = orchestratorWithLearning.lastAssembledDebugPrompt
        assertNotNull(debugPrompt)
        assertTrue("user_profile should not exist if there are no confirmed items or skills", "<user_profile>" !in debugPrompt!!)
    }
}
