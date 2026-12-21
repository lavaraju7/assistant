package com.assistant

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.models.catalog.ModelCatalogDataSource
import com.assistant.data.models.repository.ModelRepositoryImpl
import com.assistant.data.profile.UserProfileRepositoryImpl
import com.assistant.data.residency.RepositoryModelResolver
import com.assistant.data.session.SessionRepositoryImpl
import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.prompt.PromptBuilder
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.session.ChatStreamEvent
import com.assistant.domain.session.SessionOrchestrator
import com.assistant.domain.session.Turn
import com.assistant.domain.session.TurnRole
import com.assistant.engine.llm.LiteRtLmEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class DeviceM3ConversationTest {

    private lateinit var context: Context
    private lateinit var keyManager: DatabaseKeyManager
    private lateinit var database: AppDatabase
    private lateinit var llmEngine: LiteRtLmEngine
    private lateinit var modelRepository: ModelRepositoryImpl
    private lateinit var profileRepository: UserProfileRepositoryImpl
    private lateinit var sessionRepository: SessionRepositoryImpl
    private lateinit var residencyManager: ModelResidencyManager
    private lateinit var orchestrator: SessionOrchestrator
    private lateinit var installedModel: InstalledModel

    private val dbName = "device_m3_conversation.db"
    private val fixtureModelPath = "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm"

    @Before
    fun setUp() = runBlocking {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)

        keyManager = DatabaseKeyManager(context)
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)

        database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .build()

        val catalogSource = ModelCatalogDataSource(context)
        llmEngine = LiteRtLmEngine(context, dispatchers = AppDispatchers.platform())

        modelRepository = ModelRepositoryImpl(
            context = context,
            catalogDataSource = catalogSource,
            installedModelDao = database.installedModelDao(),
            llmEngine = llmEngine,
            residencyManager = testResidencyManager(llmEngine),
            dispatchers = AppDispatchers.platform()
        )
        profileRepository = UserProfileRepositoryImpl(database.userProfileDao())
        sessionRepository = SessionRepositoryImpl(database.sessionDao(), database.turnDao())

        val resolver = RepositoryModelResolver(modelRepository)
        residencyManager = ModelResidencyManager(
            deviceProfile = DeviceProfile(totalRamMb = 8192),
            modelResolver = resolver,
            engines = mapOf(
                ModelRole.CHAT to llmEngine,
                ModelRole.CHAT_FALLBACK to llmEngine
            )
        )

        orchestrator = SessionOrchestrator(
            sessionRepository = sessionRepository,
            profileRepository = profileRepository,
            residencyManager = residencyManager,
            llmEngine = llmEngine,
            promptBuilder = PromptBuilder()
        )

        // Set up user profile
        profileRepository.saveProfile(
            UserProfile(
                id = 1,
                name = "Systems Engineer",
                goals = "Concurrency and distributed systems mastery",
                preferencesJson = "{\"temperature\": 0.7, \"contextLength\": 2048}",
                isOnboarded = true
            )
        )

        // Import fixture model into app storage if not already present
        val fixtureFile = File(fixtureModelPath)
        assertTrue("Fixture model must exist on device at $fixtureModelPath", fixtureFile.exists())

        val importResult = FileInputStream(fixtureFile).use { stream ->
            modelRepository.importModel(
                fileName = "gemma-4-E2B-it.litertlm",
                inputStream = stream,
                expectedSha256 = null
            )
        }
        assertTrue("Import must succeed: $importResult", importResult is DomainResult.Success)
        installedModel = (importResult as DomainResult.Success).data
    }

    @After
    fun tearDown() = runBlocking {
        try {
            llmEngine.unload()
        } catch (_: Exception) {}
        database.close()
        context.deleteDatabase(dbName)
        val modelsDir = File(context.filesDir, "models")
        if (modelsDir.exists()) {
            modelsDir.deleteRecursively()
        }
    }

    @Test
    fun testEmptyLibraryAnswersQuestionWithModelKnowledge() = runBlocking {
        // Acceptance check: Asking about a topic with an empty library gets a real answer (P1)
        val session = orchestrator.createSession()

        val events = mutableListOf<ChatStreamEvent>()
        orchestrator.sendMessage(
            session = session,
            userText = "What is an inverted index in search engines?",
            sampling = Sampling(temperature = 0.5f),
            maxTokens = 64,
            contextTokens = 2048
        ).collect { event ->
            events.add(event)
        }

        // Verify tokens were received
        val tokenEvents = events.filterIsInstance<ChatStreamEvent.Token>()
        assertTrue("Tokens should be streamed by local model", tokenEvents.isNotEmpty())
        val generatedText = tokenEvents.last().fullText
        assertTrue("Generated response must be substantive", generatedText.length > 20)

        // Verify Finished event with source attribution
        val finishedEvents = events.filterIsInstance<ChatStreamEvent.Finished>()
        assertEquals(1, finishedEvents.size)
        assertEquals("Model knowledge", finishedEvents.first().sourceLabel)

        // Verify database persistence
        val storedTurns = sessionRepository.getTurnsForSession(session.id).first()
        assertEquals(2, storedTurns.size)

        val userTurn = storedTurns[0]
        assertEquals(TurnRole.USER, userTurn.role)
        assertEquals("What is an inverted index in search engines?", userTurn.text)

        val assistantTurn = storedTurns[1]
        assertEquals(TurnRole.ASSISTANT, assistantTurn.role)
        assertEquals("Model knowledge", assistantTurn.sourceLabel)
        assertEquals(generatedText.trim(), assistantTurn.text)

        // Verify debug prompt viewer captured exact assembled prompt
        val debugPrompt = orchestrator.lastAssembledDebugPrompt
        assertNotNull("Debug prompt must be captured for inspection", debugPrompt)
        assertTrue(debugPrompt!!.contains("SYSTEM"))
        assertTrue(debugPrompt.contains("What is an inverted index"))
        // Empty library -> no evidence section
        assertTrue("No retrieved evidence should appear with empty library", !debugPrompt.contains("<retrieved_evidence>"))
    }

    @Test
    fun testStopGenerationHaltsWithinOneSecondAndKeepsPartialReply() = runBlocking {
        // Acceptance check: Stop halts generation within one second and the partial reply is kept.
        val session = orchestrator.createSession()

        var tokensReceived = 0
        var stopStartTime = 0L
        var stopDurationMs = 0L

        val job: Job = launch {
            try {
                orchestrator.sendMessage(
                    session = session,
                    userText = "Write a very long detailed explanation of Paxos and distributed consensus protocols with many bullet points.",
                    sampling = Sampling(temperature = 0.7f),
                    maxTokens = 256,
                    contextTokens = 2048
                ).collect { event ->
                    if (event is ChatStreamEvent.Token) {
                        tokensReceived++
                    }
                }
            } catch (_: Exception) {}
        }

        // Wait until at least 3 tokens have been generated
        while (tokensReceived < 3) {
            delay(50)
        }

        // User taps Stop: cancel generation and time the halt
        stopStartTime = System.currentTimeMillis()
        job.cancel()
        job.join()
        stopDurationMs = System.currentTimeMillis() - stopStartTime

        // Verify halt time is strictly < 1000 ms (Acceptance check: within 1 second)
        assertTrue(
            "Stop must halt generation within 1 second (measured: $stopDurationMs ms)",
            stopDurationMs < 1000L
        )

        // Verify partial reply was saved to database
        val storedTurns = sessionRepository.getTurnsForSession(session.id).first()
        assertEquals("Both user turn and partial assistant turn must be stored", 2, storedTurns.size)

        val partialTurn = storedTurns[1]
        assertEquals(TurnRole.ASSISTANT, partialTurn.role)
        assertEquals("Model knowledge", partialTurn.sourceLabel)
        assertTrue("Partial turn must have tokens generated before cancellation", partialTurn.text.isNotBlank())
    }

    @Test
    fun testForceStopMidReplyReopenPreservesConversationIntact() = runBlocking {
        // Acceptance check: Force-stop mid-reply, reopen: the conversation is intact up to the last shown token.
        val session = orchestrator.createSession()

        var tokensReceived = 0
        val job = launch {
            try {
                orchestrator.sendMessage(
                    session = session,
                    userText = "Explain thread safety and mutual exclusion in operating systems in detail.",
                    maxTokens = 128
                ).collect { event ->
                    if (event is ChatStreamEvent.Token) {
                        tokensReceived++
                    }
                }
            } catch (_: Exception) {}
        }

        // Wait until at least 3 tokens have been generated
        while (tokensReceived < 3) {
            delay(50)
        }
        job.cancel()
        job.join()

        // Read pre-kill state
        val preKillTurns = sessionRepository.getTurnsForSession(session.id).first()
        assertTrue("Should have saved user and partial assistant turns", preKillTurns.size >= 2)
        val expectedPartialText = preKillTurns[1].text

        // Simulate force-stop / kill: unload native engine, close database
        llmEngine.unload()
        database.close()

        // Reopen database with key manager
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)
        val reopenedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .build()
        val reopenedSessionRepo = SessionRepositoryImpl(reopenedDb.sessionDao(), reopenedDb.turnDao())

        // Verify intact conversation after reopen
        val reopenedTurns = reopenedSessionRepo.getTurnsForSession(session.id).first()
        assertEquals(preKillTurns.size, reopenedTurns.size)
        assertEquals("Explain thread safety and mutual exclusion in operating systems in detail.", reopenedTurns[0].text)
        assertEquals(expectedPartialText, reopenedTurns[1].text)
        assertEquals("Model knowledge", reopenedTurns[1].sourceLabel)

        reopenedDb.close()
    }

    @Test
    fun testTwentyTurnConversationSummarizesOldTurnsCoherently() = runBlocking {
        // Acceptance check: a twenty-turn conversation on a technical topic stays coherent; older turns are summarized, not dropped silently.
        val session = orchestrator.createSession()

        // Pre-populate 18 turns (9 exchanges) on distributed caching with realistic multi-sentence technical responses
        val topics = listOf(
            "What is an LRU cache and how is it implemented?" to "LRU stands for Least Recently Used cache eviction. It is commonly implemented using a doubly linked list combined with a hash map to achieve O(1) lookups and updates.",
            "How does LFU differ from LRU in eviction semantics?" to "LFU tracks access frequency rather than recency. Items with the lowest invocation counts are evicted first, which helps retain frequently used items.",
            "What is write-through caching in storage architectures?" to "Write-through updates both the cache and the backing persistent storage simultaneously. This guarantees high data consistency but incurs latency on write operations.",
            "What are the benefits and risks of write-back caching?" to "Write-back writes to cache first and defers persistence to the disk. It offers high write performance but risks data loss during power failure.",
            "How does cache invalidation work in distributed microservices?" to "Cache invalidation removes stale entries via time-to-live expiration or explicit pub-sub purge events. Ensuring cross-node coherence requires careful synchronization.",
            "What is cache stampede and how does it happen?" to "Cache stampede occurs when multiple threads miss the cache simultaneously upon key expiration. They all query the database at once, degrading performance.",
            "How does a distributed mutex lock mitigate stampedes?" to "Mutex locks ensure only one worker recomputes the miss while other concurrent requests wait or serve stale data until the key is repopulated.",
            "What is consistent hashing and where is it used?" to "Consistent hashing distributes keys across nodes with minimal churn when nodes join or leave. It is widely used in DynamoDB and memcached clusters.",
            "What is a virtual node in consistent hashing rings?" to "Virtual nodes map a single physical server to multiple positions on the hash ring. This balances load distribution and prevents hot spots across partitions."
        )

        for ((idx, pair) in topics.withIndex()) {
            val userIndex = idx * 2
            val assistantIndex = userIndex + 1

            sessionRepository.saveTurn(
                Turn(
                    id = "turn-$userIndex",
                    sessionId = session.id,
                    turnIndex = userIndex,
                    role = TurnRole.USER,
                    text = pair.first,
                    createdAt = System.currentTimeMillis() + userIndex
                )
            )
            sessionRepository.saveTurn(
                Turn(
                    id = "turn-$assistantIndex",
                    sessionId = session.id,
                    turnIndex = assistantIndex,
                    role = TurnRole.ASSISTANT,
                    text = pair.second,
                    sourceLabel = "Model knowledge",
                    createdAt = System.currentTimeMillis() + assistantIndex
                )
            )
        }

        // Verify initial 18 turns in database
        val turnsBefore = sessionRepository.getTurnsForSession(session.id).first()
        assertEquals(18, turnsBefore.size)

        // Send 19th and 20th turns (10th exchange) with a tight context length (1024 tokens)
        // History budget is ~300 tokens, so older turns will exceed budget and trigger running summary!
        val lastUserMessage = "Given our discussion on caching strategies, what is the trade-off between write-through and write-back?"

        val events = mutableListOf<ChatStreamEvent>()
        orchestrator.sendMessage(
            session = session,
            userText = lastUserMessage,
            sampling = Sampling(temperature = 0.5f),
            maxTokens = 40,
            contextTokens = 1024
        ).collect { event ->
            events.add(event)
        }

        // Verify generation completed
        val finished = events.filterIsInstance<ChatStreamEvent.Finished>()
        assertEquals(1, finished.size)

        // Verify exactly 20 turns are in the database (turns 0..19)
        val turnsAfter = sessionRepository.getTurnsForSession(session.id).first()
        assertEquals(20, turnsAfter.size)
        assertEquals(lastUserMessage, turnsAfter[18].text)
        assertEquals(TurnRole.USER, turnsAfter[18].role)
        assertEquals(TurnRole.ASSISTANT, turnsAfter[19].role)
        assertTrue(turnsAfter[19].text.isNotBlank())

        // Verify running summary was updated on session and older turns were not silently dropped
        val updatedSession = sessionRepository.getSession(session.id)
        assertNotNull("Session must exist", updatedSession)
        assertNotNull("Running summary must be generated when older turns are pruned", updatedSession?.summary)
        assertTrue(
            "Summary must contain references to earlier user questions or answers",
            updatedSession!!.summary!!.contains("LRU") || updatedSession.summary!!.contains("User asked")
        )

        // Verify debug prompt contains the injected conversation summary
        val debugPrompt = orchestrator.lastAssembledDebugPrompt
        assertNotNull(debugPrompt)
        assertTrue(
            "Debug prompt must contain <conversation_summary> section with summarized turns",
            debugPrompt!!.contains("<conversation_summary>")
        )
        assertTrue(debugPrompt.contains("</conversation_summary>"))
        assertTrue(debugPrompt.contains(lastUserMessage))
    }

    @Test
    fun testRetryLastTurnReplacesAssistantReply() = runBlocking {
        val session = orchestrator.createSession()

        // Send initial message
        orchestrator.sendMessage(
            session = session,
            userText = "Name one advantage of offline AI.",
            sampling = Sampling(temperature = 0.7f),
            maxTokens = 30,
            contextTokens = 2048
        ).collect {}

        val turnsFirst = sessionRepository.getTurnsForSession(session.id).first()
        assertEquals(2, turnsFirst.size)
        val firstAssistantReply = turnsFirst[1].text
        assertTrue(firstAssistantReply.isNotBlank())

        // Retry with higher temperature
        orchestrator.retryLastTurn(
            session = session,
            sampling = Sampling(temperature = 0.9f),
            maxTokens = 30,
            contextTokens = 2048
        ).collect {}

        val turnsRetried = sessionRepository.getTurnsForSession(session.id).first()
        assertEquals("Total turns after retry must still be 2 (user + new assistant)", 2, turnsRetried.size)
        assertEquals("Name one advantage of offline AI.", turnsRetried[0].text)
        assertEquals(TurnRole.USER, turnsRetried[0].role)
        assertEquals(TurnRole.ASSISTANT, turnsRetried[1].role)
        assertEquals("Model knowledge", turnsRetried[1].sourceLabel)
        assertTrue("New assistant reply must be non-empty", turnsRetried[1].text.isNotBlank())
    }
}
