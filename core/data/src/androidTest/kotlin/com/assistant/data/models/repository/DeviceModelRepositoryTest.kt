package com.assistant.data.models.repository

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ManagedEngine
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.ModelResolver
import javax.inject.Provider
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.models.catalog.ModelCatalogDataSource
import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Token
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class DeviceModelRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var fakeEngine: FakeLlmEngine
    private lateinit var repository: ModelRepositoryImpl

    class FakeLlmEngine(
        var shouldFailLoad: Boolean = false,
        var shouldFailGenerate: Boolean = false
    ) : LlmEngine, ManagedEngine {
        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()
        override val role: ModelRole = ModelRole.CHAT
        override var loadedModel: InstalledModel? = null
        override val isLoaded: Boolean get() = loadedModel != null

        override suspend fun load(model: InstalledModel): LoadResult = load(model, LlmConfig())

        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            return if (shouldFailLoad) {
                LoadResult.Failed("Engine failed to load model")
            } else {
                _state.value = EngineState.Ready(model.id)
                loadedModel = model
                LoadResult.Success(model.id)
            }
        }

        override fun generate(request: GenerationRequest): Flow<Token> = flow {
            if (shouldFailGenerate) {
                throw RuntimeException("Generation failed")
            }
            emit(Token(text = "Hello", index = 0))
            emit(Token(text = " world", index = 1, isFinished = true))
        }

        override suspend fun unload() {
            _state.value = EngineState.Unloaded
            loadedModel = null
        }
    }

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        val passphrase = "test-passphrase-32-bytes-long!!!".toByteArray()
        val factory = SupportOpenHelperFactory(passphrase)

        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()

        fakeEngine = FakeLlmEngine()

        val catalogSource = ModelCatalogDataSource(context)
        repository = ModelRepositoryImpl(
            context = context,
            catalogDataSource = catalogSource,
            installedModelDao = database.installedModelDao(),
            llmEngine = fakeEngine,
            residencyManager = testResidencyManager(fakeEngine),
            dispatchers = AppDispatchers.platform()
        )
    }

    @After
    fun tearDown() {
        database.close()
        val modelsDir = File(context.filesDir, "models")
        if (modelsDir.exists()) {
            modelsDir.deleteRecursively()
        }
    }

    @Test
    fun testLoadCatalogFromAssetsSucceeds() = runBlocking {
        val catalog = repository.getCatalog().first()
        assertTrue("Catalog must not be empty", catalog.isNotEmpty())

        val ids = catalog.map { it.id }
        assertTrue("Catalog must include Gemma 4 E2B", ids.contains("gemma-4-e2b-it-litertlm"))
        assertTrue("Catalog must include BGE Small", ids.contains("bge-small-en-v1.5-q80"))

        for (model in catalog) {
            assertTrue("Model displayName must not be blank", model.displayName.isNotBlank())
            // Multi-file and archive models carry a hash per file instead of one for the model.
            val hashes = if (model.isMultiFile) model.files.map { it.sha256 } else listOf(model.sha256)
            hashes.forEach { assertEquals("${model.id} sha256 must be 64 characters", 64, it.length) }
            assertTrue("Model size must be positive", model.sizeBytes > 0)
        }
    }

    @Test
    fun testImportCorruptNonModelFileFailsAndLeavesNoFile() = runBlocking {
        val corruptBytes = "NOT A GGUF MODEL FILE AT ALL".toByteArray()
        val stream = ByteArrayInputStream(corruptBytes)

        val result = repository.importModel(
            fileName = "corrupt_model.gguf",
            inputStream = stream
        )

        assertTrue("Import must fail for non-GGUF file", result is DomainResult.Failure)
        val failure = result as DomainResult.Failure
        assertTrue(
            "Failure message should identify corrupt header",
            failure.message.contains("Corrupt or non-model file")
        )

        val modelsDir = File(context.filesDir, "models")
        val destFile = File(modelsDir, "corrupt_model.gguf")
        val tmpFile = File(modelsDir, "corrupt_model.gguf.tmp")

        assertFalse("Destination file must NOT exist after corrupt import", destFile.exists())
        assertFalse("Temp file must NOT exist after corrupt import", tmpFile.exists())
        assertEquals(0, database.installedModelDao().getAllModelsFlow().first().size)
    }

    @Test
    fun testImportValidGgufFileWithSmokeTestPasses() = runBlocking {
        val validGgufHeader = byteArrayOf(0x47, 0x47, 0x55, 0x46) + ByteArray(1024)
        val stream = ByteArrayInputStream(validGgufHeader)

        val result = repository.importModel(
            fileName = "custom-test.gguf",
            inputStream = stream
        )

        assertTrue("Import of valid GGUF file must succeed", result is DomainResult.Success)
        val installed = (result as DomainResult.Success).data
        assertEquals("custom-test", installed.id)
        assertEquals(ModelStatus.INSTALLED, installed.status)

        val destinationFile = File(installed.path)
        assertTrue("File must exist in models dir", destinationFile.exists())
        assertNotNull("Model must be persisted in DAO", database.installedModelDao().getModel("custom-test"))
    }

    @Test
    fun testRegisterDownloadedModelWithShaMismatchFailsAndDeletesFile() = runBlocking {
        val tempDir = File(context.cacheDir, "test_downloads").apply { mkdirs() }
        val downloadedFile = File(tempDir, "downloaded.gguf")
        downloadedFile.writeBytes("Some downloaded bytes".toByteArray())

        val catalogModel = CatalogModel(
            id = "test-model",
            role = ModelRole.CHAT,
            runtime = "llama.cpp",
            displayName = "Test Model",
            license = "Apache-2.0",
            licenseUrl = "https://example.com/license",
            fileName = "test-model.gguf",
            sizeBytes = 100,
            sha256 = "1111111111111111111111111111111111111111111111111111111111111111"
        )

        val result = repository.registerDownloadedModel(catalogModel, downloadedFile)
        assertTrue("Result must be failure on checksum mismatch", result is DomainResult.Failure)
        assertFalse("Downloaded file must be deleted on checksum mismatch", downloadedFile.exists())

        val destFile = File(File(context.filesDir, "models"), "test-model.gguf")
        assertFalse("Destination file must not exist", destFile.exists())
        assertNull("Model must not be added to DAO", database.installedModelDao().getModel("test-model"))
    }

    @Test
    fun testRegisterDownloadedModelSmokeTestFailureMarksIncompatible() = runBlocking {
        fakeEngine.shouldFailLoad = true

        val testBytes = "Downloaded weights simulation".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256")
        val sha256 = digest.digest(testBytes).joinToString("") { "%02x".format(it) }

        val tempDir = File(context.cacheDir, "test_downloads").apply { mkdirs() }
        val downloadedFile = File(tempDir, "downloaded_bad.gguf")
        downloadedFile.writeBytes(testBytes)

        val catalogModel = CatalogModel(
            id = "bad-model",
            role = ModelRole.CHAT,
            runtime = "llama.cpp",
            displayName = "Bad Model",
            license = "Apache-2.0",
            licenseUrl = "https://example.com/license",
            fileName = "bad-model.gguf",
            sizeBytes = testBytes.size.toLong(),
            sha256 = sha256
        )

        val result = repository.registerDownloadedModel(catalogModel, downloadedFile)
        assertTrue("Result must be failure when smoke test fails", result is DomainResult.Failure)

        val inDb = database.installedModelDao().getModel("bad-model")
        assertNotNull("Model should be recorded in DB for status tracking", inDb)
        assertEquals("Model must be marked INCOMPATIBLE", ModelStatus.INCOMPATIBLE.name, inDb?.status)
    }

    @Test
    fun testDeleteModelRemovesFileAndDatabaseRecord() = runBlocking {
        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val modelFile = File(modelsDir, "to_delete.gguf")
        modelFile.writeBytes("Model content to delete".toByteArray())

        val entity = InstalledModelEntity(
            id = "to-delete",
            role = ModelRole.CHAT.name,
            runtime = "llama.cpp",
            displayName = "To Delete",
            fileName = "to_delete.gguf",
            path = modelFile.absolutePath,
            sizeBytes = modelFile.length(),
            sha256 = "dummy",
            status = ModelStatus.INSTALLED.name,
            license = "Apache-2.0"
        )
        database.installedModelDao().upsertModel(entity)

        assertTrue(modelFile.exists())
        assertNotNull(database.installedModelDao().getModel("to-delete"))

        val deleteResult = repository.deleteModel("to-delete")
        assertTrue(deleteResult is DomainResult.Success)

        assertFalse("Model file must be deleted from disk", modelFile.exists())
        assertNull("Model must be deleted from database", database.installedModelDao().getModel("to-delete"))
    }

    @Test
    fun testGetStorageStatsReturnsValidNumbers() = runBlocking {
        val stats = repository.getStorageStats()
        assertTrue("Total bytes must be > 0", stats.totalBytes > 0)
        assertTrue("Free bytes must be > 0", stats.freeBytes > 0)
        assertTrue("Free bytes must be <= total bytes", stats.freeBytes <= stats.totalBytes)
    }
}

/** A residency manager over one chat engine, for smoke tests run outside Hilt. */
internal fun testResidencyManager(engine: ManagedEngine): Provider<ModelResidencyManager> {
    val manager = ModelResidencyManager(
        deviceProfile = DeviceProfile(totalRamMb = 16384),
        modelResolver = object : ModelResolver {
            override suspend fun getActiveModel(role: ModelRole): InstalledModel? = null
        },
        engines = mapOf(ModelRole.CHAT to engine, ModelRole.CHAT_FALLBACK to engine)
    )
    return Provider { manager }
}
