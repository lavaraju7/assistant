package com.assistant.feature.setup

import com.assistant.data.models.download.DownloadClient
import com.assistant.data.models.download.DownloadProgress
import com.assistant.data.models.download.KnownDownload
import com.assistant.data.models.install.ModelInstaller
import com.assistant.domain.common.DomainResult
import com.assistant.domain.common.ProcessingStage
import com.assistant.domain.common.StageStatus
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.setup.SetupIssue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val mb = 1024L * 1024L
    private val gb = 1024L * mb

    private val chat = model("chat", ModelRole.CHAT, 2500 * mb, 3200)
    private val asr = model("asr", ModelRole.ASR, 160 * mb, 1024)
    private val vad = model("vad", ModelRole.VAD, 1 * mb, 256)
    private val embed = model("embed", ModelRole.EMBEDDING, 35 * mb, 2000)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun model(id: String, role: ModelRole, size: Long, minRam: Int) = CatalogModel(
        id = id, role = role, runtime = "r", displayName = id, license = "l", licenseUrl = "",
        fileName = "$id.bin", sizeBytes = size, sha256 = "00", downloadUrl = "https://huggingface.co/$id.bin", minRamMb = minRam
    )

    private fun installedOf(m: CatalogModel) = InstalledModel(
        m.id, m.role, "r", m.displayName, m.fileName, "/m/${m.id}", m.sizeBytes, "00", ModelStatus.INSTALLED, "test"
    )

    private class Client : DownloadClient {
        val started = mutableListOf<String>()
        val cancelled = mutableListOf<Long>()
        private var nextId = 1L
        private val flows = mutableMapOf<Long, MutableSharedFlow<DownloadProgress>>()
        override fun startDownload(downloadUrl: String, fileName: String, wifiOnly: Boolean): Long {
            started += "$fileName wifiOnly=$wifiOnly"
            return nextId++.also { flows[it] = MutableSharedFlow(extraBufferCapacity = 16) }
        }
        override fun observeDownload(downloadId: Long): Flow<DownloadProgress> = flows.getValue(downloadId)
        suspend fun emit(id: Long, p: DownloadProgress) = flows.getValue(id).emit(p)
        override suspend fun cancelDownload(downloadId: Long, fileName: String?) { cancelled += downloadId }
        override suspend fun knownDownloads(): List<KnownDownload> = emptyList()
        override suspend fun forget(downloadId: Long) = Unit
    }

    private class Repo(private val catalog: List<CatalogModel>, installed: List<InstalledModel>, private val free: Long) : ModelRepository {
        val installedFlow = MutableStateFlow(installed)
        override fun getInstalledModels(): Flow<List<InstalledModel>> = installedFlow
        override suspend fun getInstalledModel(id: String) = installedFlow.value.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole) = installedFlow.value.filter { it.role == role }
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(catalog)
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> =
            DomainResult.Success(InstalledModel(catalogModel.id, catalogModel.role, "r", catalogModel.displayName, catalogModel.fileName, "/m", catalogModel.sizeBytes, "00", ModelStatus.INSTALLED, "t").also {
                installedFlow.value = installedFlow.value + it
            })
        override suspend fun getStorageStats(): StorageStats = StorageStats(free, 64 * 1024 * 1024 * 1024, 0)
    }

    private fun TestScope.create(
        installed: List<InstalledModel> = emptyList(), ramMb: Int = 6000, free: Long = 20 * gb,
        client: Client = Client(), catalog: List<CatalogModel> = listOf(chat, asr, vad, embed)
    ): Triple<SetupViewModel, Client, Repo> {
        val repo = Repo(catalog, installed, free)
        val vm = SetupViewModel(repo, ModelInstaller(client, repo, backgroundScope), DeviceProfile(ramMb))
        runCurrent()
        return Triple(vm, client, repo)
    }

    @Test
    fun showsTheRecommendedSetWithItsTotalSizeAndStartsNothingOnItsOwn() = scope.runTest {
        val (vm, client, _) = create()
        val state = vm.uiState.value
        assertEquals(listOf(ModelRole.CHAT, ModelRole.ASR, ModelRole.VAD, ModelRole.EMBEDDING), state.rows.map { it.role })
        assertTrue(state.rows.all { it.status == SetupRowStatus.WAITING })
        assertEquals(state.rows.sumOf { it.sizeBytes }, state.check!!.downloadBytes)
        assertTrue(client.started.isEmpty())
    }

    @Test
    fun installStartsEveryModelOverWifiByDefault() = scope.runTest {
        val (vm, client, _) = create()
        vm.install()
        runCurrent()
        assertEquals(4, client.started.size)
        assertTrue(client.started.all { it.endsWith("wifiOnly=true") })
        assertTrue(vm.uiState.value.rows.all { it.status == SetupRowStatus.DOWNLOADING })
    }

    @Test
    fun mobileDataIsUsedOnlyWhenTheUserAllowsIt() = scope.runTest {
        val (vm, client, _) = create()
        vm.setWifiOnly(false)
        runCurrent()
        vm.install()
        runCurrent()
        assertTrue(client.started.all { it.endsWith("wifiOnly=false") })
    }

    @Test
    fun aDownloadShowsItsProgressAndItsOwnSteps() = scope.runTest {
        val (vm, client, _) = create()
        vm.install()
        runCurrent()
        client.emit(1, DownloadProgress.Progress(1, chat.sizeBytes / 2, chat.sizeBytes))
        runCurrent()

        val row = vm.uiState.value.rows.first { it.role == ModelRole.CHAT }
        assertEquals(SetupRowStatus.DOWNLOADING, row.status)
        assertEquals(0.5f, row.fraction!!, 0.01f)
        assertEquals(StageStatus.RUNNING, row.progress!!.statusOf(ProcessingStage.DOWNLOADING_MODEL))
        assertEquals(StageStatus.WAITING, row.progress!!.statusOf(ProcessingStage.CHECKING_MODEL))
    }

    @Test
    fun aFinishedDownloadIsCheckedThenInstalled() = scope.runTest {
        val (vm, client, _) = create()
        vm.install()
        runCurrent()
        client.emit(3, DownloadProgress.Completed(3, File("vad.bin")))
        runCurrent()
        assertEquals(SetupRowStatus.INSTALLED, vm.uiState.value.rows.first { it.role == ModelRole.VAD }.status)
    }

    @Test
    fun aFailedModelCanBeRetriedAndTheOthersAreKept() = scope.runTest {
        val (vm, client, _) = create()
        vm.install()
        runCurrent()
        client.emit(1, DownloadProgress.Failed(1, "no connection"))
        client.emit(3, DownloadProgress.Completed(3, File("vad.bin")))
        runCurrent()

        val failed = vm.uiState.value.rows.first { it.role == ModelRole.CHAT }
        assertEquals(SetupRowStatus.FAILED, failed.status)
        assertEquals("no connection", failed.failure)
        assertEquals(StageStatus.FAILED, failed.progress!!.statusOf(ProcessingStage.DOWNLOADING_MODEL))
        assertTrue(vm.uiState.value.hasFailure)

        vm.retry(failed.model!!)
        runCurrent()
        assertEquals(SetupRowStatus.DOWNLOADING, vm.uiState.value.rows.first { it.role == ModelRole.CHAT }.status)
        assertEquals(SetupRowStatus.INSTALLED, vm.uiState.value.rows.first { it.role == ModelRole.VAD }.status)
    }

    @Test
    fun cancellingOneModelLeavesTheOthersDownloading() = scope.runTest {
        val (vm, client, _) = create()
        vm.install()
        runCurrent()
        vm.cancel(chat)
        runCurrent()
        val rows = vm.uiState.value.rows.associateBy { it.role }
        assertEquals(SetupRowStatus.WAITING, rows.getValue(ModelRole.CHAT).status)
        assertEquals(SetupRowStatus.DOWNLOADING, rows.getValue(ModelRole.ASR).status)
        assertEquals(listOf(1L), client.cancelled)
    }

    @Test
    fun notEnoughStorageBlocksInstallAndSaysHowMuchIsMissing() = scope.runTest {
        val (vm, client, _) = create(free = 1 * gb)
        val issue = vm.uiState.value.check!!.issues.filterIsInstance<SetupIssue.NotEnoughSpace>().single()
        assertTrue(issue.missingBytes > 0)
        vm.install()
        runCurrent()
        assertTrue(client.started.isEmpty())
    }

    @Test
    fun aPhoneTooSmallForTheChatModelDoesNotDownloadIt() = scope.runTest {
        val (vm, client, _) = create(ramMb = 2500)
        val chatRow = vm.uiState.value.rows.first { it.role == ModelRole.CHAT }
        assertEquals(SetupRowStatus.CANNOT_RUN, chatRow.status)
        vm.install()
        runCurrent()
        assertFalse(client.started.any { it.startsWith("chat") })
        assertEquals(3, client.started.size)
    }

    @Test
    fun installedModelsAreShownAsInstalledAndNotStartedAgain() = scope.runTest {
        val (vm, client, _) = create(installed = listOf(installedOf(chat), installedOf(vad)))
        val rows = vm.uiState.value.rows.associateBy { it.role }
        assertEquals(SetupRowStatus.INSTALLED, rows.getValue(ModelRole.CHAT).status)
        assertEquals(SetupRowStatus.WAITING, rows.getValue(ModelRole.ASR).status)
        vm.install()
        runCurrent()
        assertEquals(listOf("asr.bin wifiOnly=true", "embed.bin wifiOnly=true"), client.started)
    }

    @Test
    fun everythingInstalledIsDone() = scope.runTest {
        val (vm, _, _) = create(installed = listOf(chat, asr, vad, embed).map(::installedOf))
        assertTrue(vm.uiState.value.isDone)
        assertNotNull(vm.uiState.value.check)
        assertTrue(vm.uiState.value.startable.isEmpty())
    }

    @Test
    fun theMicrophoneTestWaitsForTheSpeechModel() = scope.runTest {
        val (before, _, _) = create()
        assertFalse(before.uiState.value.canTestMicrophone)
        val (after, _, _) = create(installed = listOf(installedOf(asr)))
        assertTrue(after.uiState.value.canTestMicrophone)
    }
}
