package com.assistant.data.models.install

import com.assistant.data.models.download.DownloadClient
import com.assistant.data.models.download.DownloadProgress
import com.assistant.data.models.download.DownloadWaitReason
import com.assistant.data.models.download.KnownDownload
import com.assistant.domain.common.DomainResult
import com.assistant.domain.model.CatalogFile
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ModelInstallerTest {

    private val chat = catalogModel("chat", "chat.litertlm", 1000L)
    private val embed = catalogModel("embed", "embed.gguf", 200L)

    @Test
    fun startingASecondDownloadDoesNotStopTheFirst() = runTest {
        val client = FakeDownloadClient()
        val repo = FakeModelRepository()
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.start(chat, wifiOnly = true)
        installer.start(embed, wifiOnly = true)
        runCurrent()

        client.emit(1, DownloadProgress.Progress(1, 500, 1000))
        client.emit(2, DownloadProgress.Progress(2, 100, 200))
        runCurrent()

        assertEquals(ModelInstallState.Downloading(1, 500, 1000), installer.states.value["chat"])
        assertEquals(ModelInstallState.Downloading(2, 100, 200), installer.states.value["embed"])

        client.emit(1, DownloadProgress.Completed(1, File("chat.litertlm")))
        client.emit(2, DownloadProgress.Completed(2, File("embed.gguf")))
        runCurrent()

        assertEquals(listOf("chat", "embed"), repo.registered.map { it.id })
        assertTrue(installer.states.value.isEmpty())
        assertEquals(setOf(1L, 2L), client.forgotten.toSet())
    }

    @Test
    fun startingTheSameModelTwiceDoesNotEnqueueTwice() = runTest {
        val client = FakeDownloadClient()
        val installer = ModelInstaller(client, FakeModelRepository(), backgroundScope)

        installer.start(chat, wifiOnly = true)
        installer.start(chat, wifiOnly = true)
        runCurrent()

        assertEquals(1, client.started.size)
    }

    @Test
    fun progressFallsBackToCatalogSizeAndReportsWhyItIsWaiting() = runTest {
        val client = FakeDownloadClient()
        val installer = ModelInstaller(client, FakeModelRepository(), backgroundScope)

        installer.start(chat, wifiOnly = true)
        runCurrent()
        client.emit(1, DownloadProgress.Progress(1, 0, -1))
        runCurrent()
        assertEquals(ModelInstallState.Downloading(1, 0, 1000), installer.states.value["chat"])

        client.emit(1, DownloadProgress.Paused(1, 300, -1, DownloadWaitReason.WAITING_FOR_WIFI))
        runCurrent()
        assertEquals(
            ModelInstallState.Downloading(1, 300, 1000, DownloadWaitReason.WAITING_FOR_WIFI),
            installer.states.value["chat"]
        )
    }

    @Test
    fun aFailedDownloadCanBeStartedAgain() = runTest {
        val client = FakeDownloadClient()
        val installer = ModelInstaller(client, FakeModelRepository(), backgroundScope)

        installer.start(chat, wifiOnly = true)
        runCurrent()
        client.emit(1, DownloadProgress.Failed(1, "boom"))
        runCurrent()
        assertEquals(ModelInstallState.Failed("boom"), installer.states.value["chat"])

        installer.start(chat, wifiOnly = true)
        runCurrent()
        assertEquals(2, client.started.size)
        assertEquals(ModelInstallState.Downloading(2, 0, 1000), installer.states.value["chat"])
    }

    @Test
    fun aRegistrationErrorBecomesAFailureInsteadOfLosingTheModel() = runTest {
        val client = FakeDownloadClient()
        val repo = FakeModelRepository(registerError = IllegalStateException("load crashed"))
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.start(chat, wifiOnly = true)
        runCurrent()
        client.emit(1, DownloadProgress.Completed(1, File("chat.litertlm")))
        runCurrent()

        assertEquals(ModelInstallState.Failed("load crashed"), installer.states.value["chat"])
    }

    @Test
    fun recoverAdoptsADownloadStartedBeforeTheScreenWasReopened() = runTest {
        val client = FakeDownloadClient(known = listOf(KnownDownload(7, "chat.litertlm")))
        val repo = FakeModelRepository()
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.recover(listOf(chat, embed))
        runCurrent()
        client.emit(7, DownloadProgress.Completed(7, File("chat.litertlm")))
        runCurrent()

        assertEquals(listOf("chat"), repo.registered.map { it.id })
        assertNull(installer.states.value["embed"])
    }

    @Test
    fun recoverInstallsAModelFileThatWasNeverRecorded() = runTest {
        val orphan = File("models/chat.litertlm")
        val repo = FakeModelRepository(orphans = mapOf("chat" to orphan))
        val installer = ModelInstaller(FakeDownloadClient(), repo, backgroundScope)

        installer.recover(listOf(chat, embed))
        runCurrent()

        assertEquals(listOf(orphan), repo.registeredFiles)
        assertTrue(installer.states.value.isEmpty())
    }

    @Test
    fun recoverForgetsDownloadsOfModelsAlreadyInstalled() = runTest {
        val client = FakeDownloadClient(known = listOf(KnownDownload(3, "chat.litertlm")))
        val repo = FakeModelRepository(installedIds = setOf("chat"))
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.recover(listOf(chat))
        runCurrent()

        assertEquals(listOf(3L), client.forgotten)
        assertTrue(installer.states.value.isEmpty())
    }

    @Test
    fun cancelRemovesTheDownloadAndLeavesOthersRunning() = runTest {
        val client = FakeDownloadClient()
        val installer = ModelInstaller(client, FakeModelRepository(), backgroundScope)

        installer.start(chat, wifiOnly = true)
        installer.start(embed, wifiOnly = true)
        runCurrent()
        installer.cancel(chat)
        runCurrent()

        assertEquals(listOf(1L), client.cancelled)
        assertNull(installer.states.value["chat"])
        assertTrue(installer.states.value["embed"] is ModelInstallState.Downloading)
    }

    private val whisper = CatalogModel(
        id = "whisper",
        role = ModelRole.ASR,
        runtime = "sherpa-onnx",
        displayName = "whisper",
        license = "test",
        licenseUrl = "",
        fileName = "whisper-folder",
        sizeBytes = 400L,
        sha256 = "",
        files = listOf(
            CatalogFile("encoder.onnx", "https://huggingface.co/encoder.onnx", "aa", 100L),
            CatalogFile("decoder.onnx", "https://huggingface.co/decoder.onnx", "bb", 300L)
        )
    )

    @Test
    fun aMultiFileModelDownloadsItsPartsInOrderAndInstallsThemTogether() = runTest {
        val client = FakeDownloadClient()
        val repo = FakeModelRepository()
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.start(whisper, wifiOnly = true)
        runCurrent()
        assertEquals(listOf("encoder.onnx"), client.started)

        client.emit(1, DownloadProgress.Progress(1, 50, 100))
        runCurrent()
        assertEquals(ModelInstallState.Downloading(1, 50, 400), installer.states.value["whisper"])

        client.emit(1, DownloadProgress.Completed(1, File("dl/encoder.onnx")))
        runCurrent()
        assertEquals(listOf("encoder.onnx", "decoder.onnx"), client.started)

        // Progress is the whole model's: the finished encoder plus the decoder so far.
        client.emit(2, DownloadProgress.Progress(2, 100, 300))
        runCurrent()
        assertEquals(ModelInstallState.Downloading(2, 200, 400), installer.states.value["whisper"])

        client.emit(2, DownloadProgress.Completed(2, File("dl/decoder.onnx")))
        runCurrent()
        assertEquals(listOf(listOf(File("dl/encoder.onnx"), File("dl/decoder.onnx"))), repo.registeredFileSets)
        assertEquals(setOf(1L, 2L), client.forgotten.toSet())
        assertTrue(installer.states.value.isEmpty())
    }

    @Test
    fun aFailedLaterPartFailsTheModelAndDropsTheEarlierParts() = runTest {
        val client = FakeDownloadClient()
        val repo = FakeModelRepository()
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.start(whisper, wifiOnly = true)
        runCurrent()
        client.emit(1, DownloadProgress.Completed(1, File("dl/encoder.onnx")))
        runCurrent()
        client.emit(2, DownloadProgress.Failed(2, "boom"))
        runCurrent()

        assertEquals(ModelInstallState.Failed("boom"), installer.states.value["whisper"])
        assertTrue(repo.registeredFileSets.isEmpty())
        assertEquals(setOf(1L, 2L), client.forgotten.toSet())
    }

    @Test
    fun cancellingAMultiFileDownloadRemovesEveryPart() = runTest {
        val client = FakeDownloadClient()
        val installer = ModelInstaller(client, FakeModelRepository(), backgroundScope)

        installer.start(whisper, wifiOnly = true)
        runCurrent()
        client.emit(1, DownloadProgress.Completed(1, File("dl/encoder.onnx")))
        runCurrent()
        installer.cancel(whisper)
        runCurrent()

        assertEquals(listOf(1L, 2L), client.cancelled)
        assertNull(installer.states.value["whisper"])
    }

    @Test
    fun recoverResumesAMultiFileDownloadAndStartsAgainThePartsTheSystemLost() = runTest {
        // The decoder was still downloading when the app was killed; the encoder's record is gone.
        val client = FakeDownloadClient(known = listOf(KnownDownload(5, "decoder.onnx")))
        val repo = FakeModelRepository()
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.recover(listOf(whisper))
        runCurrent()

        assertTrue(installer.states.value["whisper"] is ModelInstallState.Downloading)
        // The encoder is enqueued first, in order, and the known decoder is followed, not restarted.
        assertEquals(listOf("encoder.onnx"), client.started)
        client.emit(1, DownloadProgress.Completed(1, File("dl/encoder.onnx")))
        runCurrent()
        assertEquals(listOf("encoder.onnx"), client.started)
        client.emit(5, DownloadProgress.Completed(5, File("dl/decoder.onnx")))
        runCurrent()

        assertEquals(listOf(listOf(File("dl/encoder.onnx"), File("dl/decoder.onnx"))), repo.registeredFileSets)
        assertTrue(installer.states.value.isEmpty())
    }

    @Test
    fun recoverFollowsEveryPartOfAMultiFileDownloadTheSystemStillKnows() = runTest {
        val client = FakeDownloadClient(known = listOf(KnownDownload(5, "decoder.onnx"), KnownDownload(4, "encoder.onnx")))
        val repo = FakeModelRepository()
        val installer = ModelInstaller(client, repo, backgroundScope)

        installer.recover(listOf(whisper))
        runCurrent()
        client.emit(4, DownloadProgress.Completed(4, File("dl/encoder.onnx")))
        client.emit(5, DownloadProgress.Completed(5, File("dl/decoder.onnx")))
        runCurrent()

        assertTrue(client.started.isEmpty())
        assertEquals(listOf(listOf(File("dl/encoder.onnx"), File("dl/decoder.onnx"))), repo.registeredFileSets)
        assertEquals(setOf(4L, 5L), client.forgotten.toSet())
    }

    @Test
    fun recoverForgetsAnOlderRecordOfThePartItFollows() = runTest {
        val client = FakeDownloadClient(known = listOf(KnownDownload(3, "decoder.onnx"), KnownDownload(8, "decoder.onnx"), KnownDownload(4, "encoder.onnx")))
        val installer = ModelInstaller(client, FakeModelRepository(), backgroundScope)

        installer.recover(listOf(whisper))
        runCurrent()

        assertEquals(listOf(3L), client.forgotten)
    }

    @Test
    fun recoverInstallsAnUnrecordedMultiFileFolder() = runTest {
        val folder = File("models/whisper-folder")
        val repo = FakeModelRepository(orphans = mapOf("whisper" to folder))
        val installer = ModelInstaller(FakeDownloadClient(), repo, backgroundScope)

        installer.recover(listOf(whisper))
        runCurrent()

        assertEquals(listOf(listOf(File(folder, "encoder.onnx"), File(folder, "decoder.onnx"))), repo.registeredFileSets)
    }

    private fun catalogModel(id: String, fileName: String, size: Long) = CatalogModel(
        id = id,
        role = ModelRole.CHAT,
        runtime = "litertlm",
        displayName = id,
        license = "test",
        licenseUrl = "",
        fileName = fileName,
        sizeBytes = size,
        sha256 = "00",
        downloadUrl = "https://huggingface.co/$fileName"
    )

    private class FakeDownloadClient(private val known: List<KnownDownload> = emptyList()) : DownloadClient {
        private var nextId = 1L
        private val flows = mutableMapOf<Long, MutableSharedFlow<DownloadProgress>>()
        val started = mutableListOf<String>()
        val cancelled = mutableListOf<Long>()
        val forgotten = mutableListOf<Long>()

        private fun flowFor(id: Long) = flows.getOrPut(id) { MutableSharedFlow(replay = 16) }

        suspend fun emit(id: Long, progress: DownloadProgress) = flowFor(id).emit(progress)

        override fun startDownload(downloadUrl: String, fileName: String, wifiOnly: Boolean): Long {
            started += fileName
            return nextId++
        }

        override fun observeDownload(downloadId: Long): Flow<DownloadProgress> =
            flowFor(downloadId).transformWhile {
                emit(it)
                it !is DownloadProgress.Completed && it !is DownloadProgress.Failed
            }

        override suspend fun cancelDownload(downloadId: Long, fileName: String?) {
            cancelled += downloadId
        }

        override suspend fun knownDownloads(): List<KnownDownload> = known

        override suspend fun forget(downloadId: Long) {
            forgotten += downloadId
        }
    }

    private class FakeModelRepository(
        private val installedIds: Set<String> = emptySet(),
        private val orphans: Map<String, File> = emptyMap(),
        private val registerError: Exception? = null
    ) : ModelRepository {
        val registered = mutableListOf<InstalledModel>()
        val registeredFiles = mutableListOf<File>()

        override fun getInstalledModels(): Flow<List<InstalledModel>> = flowOf(registered)
        override suspend fun getInstalledModel(id: String): InstalledModel? =
            if (id in installedIds) installed(id, File(id)) else registered.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> = emptyList()
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(
            fileName: String,
            inputStream: InputStream,
            expectedSha256: String?,
            onProgress: (bytesCopied: Long) -> Unit
        ): DomainResult<InstalledModel> = DomainResult.Failure("unused")

        override suspend fun registerDownloadedModel(
            catalogModel: CatalogModel,
            downloadedFile: File
        ): DomainResult<InstalledModel> {
            registerError?.let { throw it }
            val model = installed(catalogModel.id, downloadedFile)
            registered += model
            registeredFiles += downloadedFile
            return DomainResult.Success(model)
        }

        val registeredFileSets = mutableListOf<List<File>>()

        override suspend fun registerDownloadedFiles(
            catalogModel: CatalogModel,
            downloadedFiles: List<File>
        ): DomainResult<InstalledModel> {
            if (!catalogModel.isMultiFile) return registerDownloadedModel(catalogModel, downloadedFiles.single())
            registeredFileSets += downloadedFiles
            val model = installed(catalogModel.id, File(catalogModel.fileName))
            registered += model
            return DomainResult.Success(model)
        }

        override suspend fun findUnregisteredModelFile(catalogModel: CatalogModel): File? = orphans[catalogModel.id]
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)

        private fun installed(id: String, file: File) = InstalledModel(
            id = id, role = ModelRole.CHAT, runtime = "litertlm", displayName = id,
            fileName = file.name, path = file.path, sizeBytes = 1, sha256 = "00",
            status = ModelStatus.INSTALLED, license = "test"
        )
    }
}
