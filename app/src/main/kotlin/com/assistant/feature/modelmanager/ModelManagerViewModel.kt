package com.assistant.feature.modelmanager

import kotlinx.coroutines.flow.distinctUntilChanged
import com.assistant.domain.model.ModelAvailability
import com.assistant.domain.model.ModelAvailabilityRule
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ModelResidencyManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.data.models.install.ModelInstallEvent
import com.assistant.data.models.install.ModelInstallState
import com.assistant.data.models.install.ModelInstaller
import com.assistant.domain.common.DomainResult
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import javax.inject.Inject

sealed interface ImportUiState {
    data object Idle : ImportUiState
    data class Importing(val bytesCopied: Long) : ImportUiState
    data class Failed(val error: String) : ImportUiState
    data object Success : ImportUiState
}

/** One catalog model and where it stands on this device. */
data class CatalogEntry(
    val model: CatalogModel,
    val isInstalled: Boolean,
    /** Null when nothing is in progress and nothing failed. */
    val installState: ModelInstallState?
)

data class PendingDownload(val model: CatalogModel, val wifiOnly: Boolean = true)

data class ModelManagerUiState(
    val installedModels: List<InstalledModel> = emptyList(),
    val catalog: List<CatalogEntry> = emptyList(),
    val storageStats: StorageStats = StorageStats(0L, 0L, 0L),
    val pendingDownload: PendingDownload? = null,
    val pendingDelete: InstalledModel? = null,
    val importState: ImportUiState = ImportUiState.Idle,
    val isLoading: Boolean = true,
    val userMessage: String? = null,
    /** Banner state (M11 Task 10, SPEC.md S7): chat plus every installed role, three states as on Home. */
    val availability: ModelAvailability = ModelAvailabilityRule.availability(emptySet(), emptySet(), emptySet()),
    /** Ids of models in memory now, for the "Active" badge. A snapshot: the residency manager has no stream. */
    val loadedModelIds: Set<String> = emptySet()
) {
    val usableModelCount: Int get() = installedModels.count { it.status == ModelStatus.INSTALLED }
}

@HiltViewModel
class ModelManagerViewModel @Inject constructor(
    private val modelRepository: ModelRepository,
    private val installer: ModelInstaller,
    private val residencyManager: ModelResidencyManager? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ModelManagerUiState())
    val uiState: StateFlow<ModelManagerUiState> = _uiState.asStateFlow()

    init {
        // Storage and residency are recomputed only when the installed list changes, not on
        // every download progress tick (O9).
        viewModelScope.launch {
            modelRepository.getInstalledModels().distinctUntilChanged().collect { installed ->
                val stats = modelRepository.getStorageStats()
                val installedRoles = installed.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet()
                val loaded = ModelRole.entries.mapNotNull { residencyManager?.getLoadedModel(it) }
                _uiState.update {
                    it.copy(
                        installedModels = installed,
                        storageStats = stats,
                        isLoading = false,
                        availability = ModelAvailabilityRule.availability(
                            requiredRoles = installedRoles + ModelRole.CHAT,
                            installedRoles = installedRoles,
                            loadedRoles = loaded.map { m -> m.role }.toSet()
                        ),
                        loadedModelIds = loaded.map { m -> m.id }.toSet()
                    )
                }
            }
        }
        viewModelScope.launch {
            val catalog = modelRepository.getCatalog().first()
            combine(modelRepository.getInstalledModels(), installer.states) { installed, states ->
                catalog.map { model ->
                    CatalogEntry(
                        model = model,
                        isInstalled = installed.any { it.id == model.id && it.status == ModelStatus.INSTALLED },
                        installState = states[model.id]
                    )
                }
            }.collect { entries ->
                _uiState.update { it.copy(catalog = entries) }
            }
        }
        viewModelScope.launch {
            installer.events.collect { event ->
                if (event is ModelInstallEvent.Installed) {
                    _uiState.update { it.copy(userMessage = "${event.model.displayName} is installed and ready.") }
                }
            }
        }
        viewModelScope.launch {
            installer.recover(modelRepository.getCatalog().first())
        }
    }

    fun requestDownload(model: CatalogModel) {
        _uiState.update { it.copy(pendingDownload = PendingDownload(model)) }
    }

    fun toggleWifiOnly(wifiOnly: Boolean) {
        _uiState.update { state ->
            state.copy(pendingDownload = state.pendingDownload?.copy(wifiOnly = wifiOnly))
        }
    }

    fun cancelConfirmation() {
        _uiState.update { it.copy(pendingDownload = null) }
    }

    fun confirmDownload() {
        val pending = _uiState.value.pendingDownload ?: return
        _uiState.update { it.copy(pendingDownload = null) }
        installer.start(pending.model, pending.wifiOnly)
    }

    fun cancelDownload(model: CatalogModel) = installer.cancel(model)

    fun dismissFailure(model: CatalogModel) = installer.dismissFailure(model.id)

    fun importLocalFile(
        fileName: String,
        inputStream: InputStream,
        expectedSha256: String? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(importState = ImportUiState.Importing(0L)) }
            val result = inputStream.use {
                modelRepository.importModel(
                    fileName = fileName,
                    inputStream = it,
                    expectedSha256 = expectedSha256,
                    onProgress = { copied ->
                        _uiState.update { state -> state.copy(importState = ImportUiState.Importing(copied)) }
                    }
                )
            }

            when (result) {
                is DomainResult.Success -> {
                    val stats = modelRepository.getStorageStats()
                    _uiState.update {
                        it.copy(
                            importState = ImportUiState.Success,
                            storageStats = stats,
                            userMessage = "Imported ${result.data.displayName}."
                        )
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update { it.copy(importState = ImportUiState.Failed(result.message)) }
                }
            }
        }
    }

    fun dismissImportState() {
        _uiState.update { it.copy(importState = ImportUiState.Idle) }
    }

    fun requestDelete(model: InstalledModel) {
        _uiState.update { it.copy(pendingDelete = model) }
    }

    fun cancelDelete() {
        _uiState.update { it.copy(pendingDelete = null) }
    }

    fun confirmDelete() {
        val model = _uiState.value.pendingDelete ?: return
        _uiState.update { it.copy(pendingDelete = null) }
        viewModelScope.launch {
            modelRepository.deleteModel(model.id)
            val stats = modelRepository.getStorageStats()
            _uiState.update { it.copy(storageStats = stats, userMessage = "${model.displayName} deleted.") }
        }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }
}
