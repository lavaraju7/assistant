package com.assistant.domain.residency

import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeManagedEngine(
    override val role: ModelRole
) : ManagedEngine {
    override var isLoaded: Boolean = false
    override var loadedModel: InstalledModel? = null
    var loadCount: Int = 0
    var unloadCount: Int = 0

    override suspend fun load(model: InstalledModel): LoadResult {
        isLoaded = true
        loadedModel = model
        loadCount++
        return LoadResult.Success(model.id)
    }

    override suspend fun unload() {
        isLoaded = false
        loadedModel = null
        unloadCount++
    }
}

class FakeModelResolver : ModelResolver {
    private val models = mutableMapOf<ModelRole, InstalledModel>()

    fun register(model: InstalledModel) {
        models[model.role] = model
    }

    override suspend fun getActiveModel(role: ModelRole): InstalledModel? {
        return models[role]
    }
}

class ModelResidencyManagerTest {

    private lateinit var chatEngine: FakeManagedEngine
    private lateinit var asrEngine: FakeManagedEngine
    private lateinit var vadEngine: FakeManagedEngine
    private lateinit var embeddingEngine: FakeManagedEngine
    private lateinit var resolver: FakeModelResolver

    private val chatModel = InstalledModel(
        id = "qwen-3b",
        role = ModelRole.CHAT,
        runtime = "llama.cpp",
        displayName = "Qwen 3B",
        fileName = "qwen.gguf",
        path = "/models/qwen.gguf",
        sizeBytes = 2_000_000_000L,
        sha256 = "hash1",
        status = ModelStatus.INSTALLED,
        license = "Qwen"
    )

    private val asrModel = InstalledModel(
        id = "whisper-base",
        role = ModelRole.ASR,
        runtime = "sherpa-onnx",
        displayName = "Whisper Base",
        fileName = "whisper.onnx",
        path = "/models/whisper.onnx",
        sizeBytes = 150_000_000L,
        sha256 = "hash2",
        status = ModelStatus.INSTALLED,
        license = "MIT"
    )

    private val vadModel = InstalledModel(
        id = "silero-vad",
        role = ModelRole.VAD,
        runtime = "sherpa-onnx",
        displayName = "Silero VAD",
        fileName = "silero.onnx",
        path = "/models/silero.onnx",
        sizeBytes = 2_000_000L,
        sha256 = "hash3",
        status = ModelStatus.INSTALLED,
        license = "MIT"
    )

    private val lightEmbeddingModel = InstalledModel(
        id = "bge-micro",
        role = ModelRole.EMBEDDING,
        runtime = "llama.cpp",
        displayName = "BGE Micro",
        fileName = "bge-micro.gguf",
        path = "/models/bge-micro.gguf",
        sizeBytes = 50_000_000L, // 50 MB <= 150 MB -> light
        sha256 = "hash4",
        status = ModelStatus.INSTALLED,
        license = "Apache-2.0"
    )

    private val heavyEmbeddingModel = InstalledModel(
        id = "bge-large",
        role = ModelRole.EMBEDDING,
        runtime = "llama.cpp",
        displayName = "BGE Large",
        fileName = "bge-large.gguf",
        path = "/models/bge-large.gguf",
        sizeBytes = 350_000_000L, // 350 MB > 150 MB -> heavy
        sha256 = "hash5",
        status = ModelStatus.INSTALLED,
        license = "Apache-2.0"
    )

    @Before
    fun setUp() {
        chatEngine = FakeManagedEngine(ModelRole.CHAT)
        asrEngine = FakeManagedEngine(ModelRole.ASR)
        vadEngine = FakeManagedEngine(ModelRole.VAD)
        embeddingEngine = FakeManagedEngine(ModelRole.EMBEDDING)

        resolver = FakeModelResolver().apply {
            register(chatModel)
            register(asrModel)
            register(vadModel)
            register(lightEmbeddingModel)
        }
    }

    private fun createManager(totalRamMb: Int): ModelResidencyManager {
        return ModelResidencyManager(
            deviceProfile = DeviceProfile(totalRamMb = totalRamMb),
            modelResolver = resolver,
            engines = mapOf(
                ModelRole.CHAT to chatEngine,
                ModelRole.ASR to asrEngine,
                ModelRole.VAD to vadEngine,
                ModelRole.EMBEDDING to embeddingEngine
            )
        )
    }

    @Test
    fun `conflicting lease unloads the other model on 8GB profile`() = runTest {
        val manager = createManager(totalRamMb = 8192)

        // 1. Lease Chat
        manager.withModel(ModelRole.CHAT) {
            assertTrue(chatEngine.isLoaded)
            assertEquals("qwen-3b", chatEngine.loadedModel?.id)
        }
        // Model remains warm
        assertTrue(chatEngine.isLoaded)
        assertEquals(0, manager.getActiveLeaseCount(ModelRole.CHAT))

        // 2. Request conflicting ASR lease
        manager.withModel(ModelRole.ASR) {
            // Chat must be unloaded before ASR executes
            assertFalse(chatEngine.isLoaded)
            assertEquals(1, chatEngine.unloadCount)
            assertTrue(asrEngine.isLoaded)
            assertEquals("whisper-base", asrEngine.loadedModel?.id)
        }

        // ASR remains warm
        assertTrue(asrEngine.isLoaded)
        assertFalse(chatEngine.isLoaded)
    }

    @Test
    fun `12GB profile allows Chat and ASR coexistence`() = runTest {
        val manager = createManager(totalRamMb = 12288) // 12 GB RAM

        // 1. Warm Chat
        manager.withModel(ModelRole.CHAT) {
            assertTrue(chatEngine.isLoaded)
        }

        // 2. Lease ASR: on 12 GB profile, Chat is NOT unloaded!
        manager.withModel(ModelRole.ASR) {
            assertTrue(chatEngine.isLoaded)
            assertTrue(asrEngine.isLoaded)
            assertEquals(0, chatEngine.unloadCount)
        }

        // Both remain warm and loaded
        assertTrue(chatEngine.isLoaded)
        assertTrue(asrEngine.isLoaded)
    }

    @Test
    fun `trim memory unloads warm model but keeps active lease`() = runTest {
        val manager = createManager(totalRamMb = 8192)

        // 1. Warm Chat
        manager.withModel(ModelRole.CHAT) {
            assertTrue(chatEngine.isLoaded)
        }
        assertTrue(chatEngine.isLoaded)

        // 2. Memory pressure NORMAL does nothing
        manager.onTrimMemory(MemoryPressure.NORMAL)
        assertTrue(chatEngine.isLoaded)

        // 3. RUNNING_LOW unloads idle warm models
        manager.onTrimMemory(MemoryPressure.RUNNING_LOW)
        assertFalse(chatEngine.isLoaded)
        assertEquals(1, chatEngine.unloadCount)

        // 4. If a model has an active lease, trimMemory does not kill it mid-execution
        manager.withModel(ModelRole.CHAT) {
            manager.onTrimMemory(MemoryPressure.CRITICAL)
            assertTrue("Active lease must not be prematurely torn down during execution", chatEngine.isLoaded)
        }
        // Once lease finishes, subsequent trim will unload it
        manager.onTrimMemory(MemoryPressure.CRITICAL)
        assertFalse(chatEngine.isLoaded)
    }

    @Test
    fun `embedding model residency rule based on 150MB threshold`() = runTest {
        val manager = createManager(totalRamMb = 8192)

        // 1. Chat is warm
        manager.withModel(ModelRole.CHAT) {}
        assertTrue(chatEngine.isLoaded)

        // 2. Light embedding (50 MB <= 150 MB) does NOT conflict with heavy Chat
        manager.withModel(lightEmbeddingModel) {
            assertTrue(chatEngine.isLoaded)
            assertTrue(embeddingEngine.isLoaded)
        }
        assertTrue(chatEngine.isLoaded)

        // 3. Heavy embedding (350 MB > 150 MB) conflicts with heavy Chat and unloads it
        manager.withModel(heavyEmbeddingModel) {
            assertFalse(chatEngine.isLoaded)
            assertTrue(embeddingEngine.isLoaded)
        }
        assertFalse(chatEngine.isLoaded)
    }

    @Test
    fun `VAD is exempt from residency conflicts`() = runTest {
        val manager = createManager(totalRamMb = 8192)

        manager.withModel(ModelRole.CHAT) {}
        assertTrue(chatEngine.isLoaded)

        // VAD is tiny, never heavy, never unloads Chat
        manager.withModel(ModelRole.VAD) {
            assertTrue(chatEngine.isLoaded)
            assertTrue(vadEngine.isLoaded)
        }
        assertTrue(chatEngine.isLoaded)
        assertTrue(vadEngine.isLoaded)
    }

    @Test
    fun `5-minute background or idle timeout unloads warm models`() = runTest {
        val manager = createManager(totalRamMb = 8192)

        val t0 = 100_000L
        manager.withModel(ModelRole.CHAT) {}
        assertTrue(chatEngine.isLoaded)

        // After 2 minutes idle: still warm
        manager.checkIdleTimeout(now = t0 + 2 * 60 * 1000L)
        assertTrue(chatEngine.isLoaded)

        // Background app at t0 + 2 min
        manager.onAppBackgrounded(now = t0 + 2 * 60 * 1000L)

        // Check after 3 minutes in background (total 5 min): still warm
        manager.checkIdleTimeout(now = t0 + 5 * 60 * 1000L)
        assertTrue(chatEngine.isLoaded)

        // Check after 5 minutes in background (t0 + 7 min): unloaded!
        manager.checkIdleTimeout(now = t0 + 7 * 60 * 1000L + 1L)
        assertFalse(chatEngine.isLoaded)
    }

    @Test
    fun `conflicting request waits for the active lease instead of failing`() = runTest {
        val manager = createManager(totalRamMb = 8192)
        val chatMayFinish = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()

        val chat = launch {
            manager.withModel(ModelRole.CHAT) {
                events += "chat started"
                chatMayFinish.await()
                events += "chat finished"
            }
        }
        runCurrent()
        val asr = launch {
            manager.withModel(ModelRole.ASR) {
                events += "asr ran"
            }
        }
        runCurrent()
        assertEquals(listOf("chat started"), events)
        assertFalse(asrEngine.isLoaded)

        chatMayFinish.complete(Unit)
        chat.join()
        asr.join()

        assertEquals(listOf("chat started", "chat finished", "asr ran"), events)
        assertFalse(chatEngine.isLoaded)
        assertTrue(asrEngine.isLoaded)
    }

    @Test
    fun `nested conflicting request in the same caller still fails rather than deadlock`() = runTest {
        val manager = createManager(totalRamMb = 8192)

        manager.withModel(ModelRole.CHAT) {
            val failure = runCatching { manager.withModel(ModelRole.ASR) {} }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
        }
        assertEquals(0, manager.getActiveLeaseCount(ModelRole.CHAT))
    }

    @Test
    fun `release time comes from the injected clock`() = runTest {
        var now = 1_000L
        val manager = ModelResidencyManager(
            deviceProfile = DeviceProfile(totalRamMb = 8192),
            modelResolver = resolver,
            engines = mapOf(ModelRole.CHAT to chatEngine),
            idleTimeoutMs = 100L,
            clock = { now }
        )
        manager.withModel(ModelRole.CHAT) {}
        now = 1_050L
        manager.checkIdleTimeout()
        assertTrue(chatEngine.isLoaded)
        now = 1_100L
        manager.checkIdleTimeout()
        assertFalse(chatEngine.isLoaded)
    }
}
