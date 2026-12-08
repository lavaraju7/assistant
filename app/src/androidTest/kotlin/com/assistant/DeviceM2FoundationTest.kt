package com.assistant

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.models.catalog.ModelCatalogDataSource
import com.assistant.data.models.download.ModelDownloader
import com.assistant.data.models.repository.ModelRepositoryImpl
import com.assistant.data.profile.UserProfileRepositoryImpl
import com.assistant.data.session.SessionRepositoryImpl
import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.ChatRole
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.profile.UserProfile
import com.assistant.engine.llm.LiteRtLmEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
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
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class DeviceM2FoundationTest {

    private lateinit var context: Context
    private lateinit var keyManager: DatabaseKeyManager
    private lateinit var database: AppDatabase
    private lateinit var llmEngine: LiteRtLmEngine
    private lateinit var modelRepository: ModelRepositoryImpl
    private lateinit var profileRepository: UserProfileRepositoryImpl
    private lateinit var sessionRepository: SessionRepositoryImpl
    private lateinit var modelDownloader: ModelDownloader

    private val dbName = "device_m2_acceptance.db"
    private val fixtureModelPath = "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm"

    @Before
    fun setUp() {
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
        modelDownloader = ModelDownloader(context, dispatchers = AppDispatchers.platform())
    }

    @After
    fun tearDown() = runBlocking {
        llmEngine.unload()
        database.close()
        context.deleteDatabase(dbName)
        val modelsDir = File(context.filesDir, "models")
        if (modelsDir.exists()) {
            modelsDir.deleteRecursively()
        }
    }

    @Test
    fun testOnboardingProfilePersistenceAndReopen() = runBlocking {
        // Initial state: no profile
        val initialProfile = profileRepository.getProfile()
        assertNull("Initial profile should be null on clean start", initialProfile)

        // Complete onboarding
        val profile = UserProfile(
            id = 1,
            name = "Test Engineer",
            goals = "System architecture and technical interview preparation",
            isOnboarded = true,
            updatedAt = System.currentTimeMillis()
        )
        profileRepository.saveProfile(profile)

        val saved = profileRepository.getProfile()
        assertNotNull("Saved profile must not be null", saved)
        assertEquals("Test Engineer", saved?.name)
        assertTrue("Profile must be marked onboarded", saved?.isOnboarded == true)

        // Simulate app kill and reopen: close database and recreate from disk
        database.close()
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)
        val reopenedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .build()
        val reopenedProfileRepo = UserProfileRepositoryImpl(reopenedDb.userProfileDao())

        val reopenedProfile = reopenedProfileRepo.getProfile()
        assertNotNull("Profile must persist across app restart", reopenedProfile)
        assertEquals("Test Engineer", reopenedProfile?.name)
        assertEquals("System architecture and technical interview preparation", reopenedProfile?.goals)
        assertTrue(reopenedProfile?.isOnboarded == true)
        reopenedDb.close()
    }

    @Test
    fun testModelImportFromLocalFileWithSmokeTestAndPersistence() = runBlocking {
        val fixtureFile = File(fixtureModelPath)
        assertTrue(
            "Local model fixture must exist on device at $fixtureModelPath",
            fixtureFile.exists() && fixtureFile.length() > 0
        )

        val fileName = "gemma-4-e2b-it-imported.litertlm"
        var progressRecorded = 0L

        // Import model from local file stream (offline)
        val importResult = FileInputStream(fixtureFile).use { stream ->
            modelRepository.importModel(
                fileName = fileName,
                inputStream = stream,
                expectedSha256 = null,
                onProgress = { bytes -> progressRecorded = bytes }
            )
        }

        assertTrue("Import must succeed with valid model fixture", importResult is DomainResult.Success)
        val installedModel = (importResult as DomainResult.Success).data
        assertEquals(ModelStatus.INSTALLED, installedModel.status)
        assertEquals(ModelRole.CHAT, installedModel.role)
        assertTrue("Progress should report bytes copied", progressRecorded > 0)

        // Verify file is placed in private storage
        val destinationFile = File(installedModel.path)
        assertTrue("Installed model file must exist in app storage", destinationFile.exists())
        assertEquals(fixtureFile.length(), destinationFile.length())

        // Verify model is stored in database
        val inDao = database.installedModelDao().getModel(installedModel.id)
        assertNotNull("Model record must exist in Room database", inDao)
        assertEquals(ModelStatus.INSTALLED.name, inDao?.status)

        // Verify model can run inference completely offline
        val loadResult = llmEngine.load(installedModel, LlmConfig(contextTokens = 1024, threads = 4))
        assertTrue("Model load must succeed", loadResult is LoadResult.Success)

        val request = GenerationRequest(
            messages = listOf(ChatMessage(ChatRole.USER, "Answer with one word: is water wet?")),
            maxTokens = 8
        )
        val tokens = llmEngine.generate(request).take(5).toList()
        assertTrue("Inference must produce output tokens", tokens.isNotEmpty())
        llmEngine.unload()

        // Simulate kill and reopen: close DB and reopen
        database.close()
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)
        val reopenedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .build()
        val reopenedModel = reopenedDb.installedModelDao().getModel(installedModel.id)
        assertNotNull("Installed model must persist across app restart", reopenedModel)
        assertEquals(installedModel.id, reopenedModel?.id)
        assertEquals(ModelStatus.INSTALLED.name, reopenedModel?.status)
        reopenedDb.close()
    }

    @Test
    fun testImportCorruptFileFailsAndLeavesNoPartialFile() = runBlocking {
        val corruptBytes = "CORRUPT_NOT_A_VALID_GGUF_HEADER_BYTES".toByteArray()
        val stream = ByteArrayInputStream(corruptBytes)

        val result = modelRepository.importModel(
            fileName = "corrupt.gguf",
            inputStream = stream
        )

        assertTrue("Import of corrupt file must fail", result is DomainResult.Failure)
        val failure = result as DomainResult.Failure
        assertTrue(failure.message.contains("Corrupt or non-model file"))

        val modelsDir = File(context.filesDir, "models")
        val destFile = File(modelsDir, "corrupt.gguf")
        val tmpFile = File(modelsDir, "corrupt.gguf.tmp")

        assertFalse("Destination file must not exist on corrupt import", destFile.exists())
        assertFalse("Temporary file must not exist on corrupt import", tmpFile.exists())
        assertEquals(0, database.installedModelDao().getAllModelsFlow().first().size)
    }

    @Test
    fun testCancelledDownloadLeavesNoFile() = runBlocking {
        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val fakeDownloadedFile = File(downloadsDir, "cancelled_model.gguf")
        fakeDownloadedFile.writeBytes("Simulated partial download bytes".toByteArray())
        assertTrue("Test file should initially exist", fakeDownloadedFile.exists())

        // Cancel download
        modelDownloader.cancelDownload(downloadId = 999999L, fileName = "cancelled_model.gguf")
        assertFalse("Cancelled download file must be cleaned up and deleted", fakeDownloadedFile.exists())
    }

    @Test
    fun testDeleteModelRemovesFileAndDatabaseEntry() = runBlocking {
        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val testFile = File(modelsDir, "sample_delete.gguf")
        testFile.writeBytes("Temporary file bytes".toByteArray())

        val candidate = com.assistant.data.db.entity.InstalledModelEntity(
            id = "sample-delete",
            role = ModelRole.CHAT.name,
            runtime = "litertlm",
            displayName = "Sample Delete",
            fileName = "sample_delete.gguf",
            path = testFile.absolutePath,
            sizeBytes = testFile.length(),
            sha256 = "dummy_sha",
            status = ModelStatus.INSTALLED.name,
            license = "Apache-2.0"
        )
        database.installedModelDao().upsertModel(candidate)

        assertTrue(testFile.exists())
        assertNotNull(database.installedModelDao().getModel("sample-delete"))

        val deleteResult = modelRepository.deleteModel("sample-delete")
        assertTrue("Delete must succeed", deleteResult is DomainResult.Success)

        assertFalse("Model file must be deleted from disk", testFile.exists())
        assertNull("Model entity must be removed from DB", database.installedModelDao().getModel("sample-delete"))
    }
}
