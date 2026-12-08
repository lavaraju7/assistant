package com.assistant.feature.modelmanager

import com.assistant.data.models.download.DownloadClient
import com.assistant.data.models.download.DownloadProgress
import com.assistant.data.models.download.KnownDownload
import com.assistant.data.models.install.ModelInstallState
import com.assistant.data.models.install.ModelInstaller
import com.assistant.domain.common.DomainResult
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ModelManagerViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private val chat = catalogModel("chat", 1000L)
    private val embed = catalogModel("embed", 200L)

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun confirmingASecondDownloadKeepsTheFirstOneVisible() = scope.runTest {
        val repo = FakeRepo(listOf(chat, embed))
        val vm = ModelManagerViewModel(repo, ModelInstaller(IdleDownloadClient(), repo, backgroundScope))
        runCurrent()

        vm.requestDownload(chat)
        vm.confirmDownload()
        vm.requestDownload(embed)
        runCurrent()

        // The confirmation for the second model must not wipe out the first download.
        assertTrue(vm.uiState.value.catalog.first { it.model.id == "chat" }.installState is ModelInstallState.Downloading)
        assertEquals(embed, vm.uiState.value.pendingDownload?.model)

        vm.confirmDownload()
        runCurrent()

        val states = vm.uiState.value.catalog.map { it.installState }
        assertTrue(states.all { it is ModelInstallState.Downloading })
        assertNull(vm.uiState.value.pendingDownload)
    }

    @Test
    fun deleteWaitsForConfirmation() = scope.runTest {
        val installed = InstalledModel(
            "chat", ModelRole.CHAT, "litertlm", "chat", "chat.litertlm", "/m/chat", 1000, "00",
            ModelStatus.INSTALLED, "test"
        )
        val repo = FakeRepo(listOf(chat), installed = listOf(installed))
        val vm = ModelManagerViewModel(repo, ModelInstaller(IdleDownloadClient(), repo, backgroundScope))
        runCurrent()

        vm.requestDelete(installed)
        runCurrent()
        assertTrue(repo.deleted.isEmpty())

        vm.confirmDelete()
        runCurrent()
        assertEquals(listOf("chat"), repo.deleted)
    }

    // --- M11 Task 10: banner (SPEC.md S7) ---

    @Test
    fun bannerIsMissingWithoutAChatModel() = scope.runTest {
        val embedding = InstalledModel(
            "embed", ModelRole.EMBEDDING, "llama.cpp", "embed", "embed.gguf", "/m/embed", 200, "00",
            ModelStatus.INSTALLED, "test"
        )
        val repo = FakeRepo(listOf(chat, embed), installed = listOf(embedding))
        val vm = ModelManagerViewModel(repo, ModelInstaller(IdleDownloadClient(), repo, backgroundScope))
        runCurrent()

        assertEquals(com.assistant.domain.model.ModelReadiness.MISSING, vm.uiState.value.availability.readiness)
        assertEquals(setOf(ModelRole.CHAT), vm.uiState.value.availability.missingRoles)
    }

    @Test
    fun bannerIsReadyWithAnInstalledChatModelAndNoneLoaded() = scope.runTest {
        val installed = InstalledModel(
            "chat", ModelRole.CHAT, "litertlm", "chat", "chat.litertlm", "/m/chat", 1000, "00",
            ModelStatus.INSTALLED, "test"
        )
        val repo = FakeRepo(listOf(chat), installed = listOf(installed))
        val vm = ModelManagerViewModel(repo, ModelInstaller(IdleDownloadClient(), repo, backgroundScope))
        runCurrent()

        val state = vm.uiState.value
        assertEquals(com.assistant.domain.model.ModelReadiness.INSTALLED_NOT_LOADED, state.availability.readiness)
        assertEquals(1, state.usableModelCount)
        assertTrue("no residency manager: nothing is marked active", state.loadedModelIds.isEmpty())
    }

    @Test
    fun aModelThatFailedItsCheckIsNotCountedAsUsable() = scope.runTest {
        val broken = InstalledModel(
            "chat", ModelRole.CHAT, "litertlm", "chat", "chat.litertlm", "/m/chat", 1000, "00",
            ModelStatus.INCOMPATIBLE, "test"
        )
        val repo = FakeRepo(listOf(chat), installed = listOf(broken))
        val vm = ModelManagerViewModel(repo, ModelInstaller(IdleDownloadClient(), repo, backgroundScope))
        runCurrent()

        assertEquals(0, vm.uiState.value.usableModelCount)
        assertEquals(com.assistant.domain.model.ModelReadiness.MISSING, vm.uiState.value.availability.readiness)
    }

    private fun catalogModel(id: String, size: Long) = CatalogModel(
        id = id, role = ModelRole.CHAT, runtime = "litertlm", displayName = id, license = "test",
        licenseUrl = "", fileName = "$id.bin", sizeBytes = size, sha256 = "00",
        downloadUrl = "https://huggingface.co/$id.bin"
    )

    private class IdleDownloadClient : DownloadClient {
        private var nextId = 1L
        override fun startDownload(downloadUrl: String, fileName: String, wifiOnly: Boolean): Long = nextId++
        override fun observeDownload(downloadId: Long): Flow<DownloadProgress> = MutableSharedFlow()
        override suspend fun cancelDownload(downloadId: Long, fileName: String?) = Unit
        override suspend fun knownDownloads(): List<KnownDownload> = emptyList()
        override suspend fun forget(downloadId: Long) = Unit
    }

    private class FakeRepo(
        private val catalog: List<CatalogModel>,
        installed: List<InstalledModel> = emptyList()
    ) : ModelRepository {
        private val installedFlow = MutableStateFlow(installed)
        val deleted = mutableListOf<String>()

        override fun getInstalledModels(): Flow<List<InstalledModel>> = installedFlow
        override suspend fun getInstalledModel(id: String) = installedFlow.value.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole) = installedFlow.value.filter { it.role == role }
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(catalog)
        override suspend fun deleteModel(id: String): DomainResult<Unit> {
            deleted += id
            installedFlow.value = installedFlow.value.filterNot { it.id == id }
            return DomainResult.Success(Unit)
        }
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(
            fileName: String,
            inputStream: InputStream,
            expectedSha256: String?,
            onProgress: (bytesCopied: Long) -> Unit
        ): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> =
            DomainResult.Failure("unused")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }
}
