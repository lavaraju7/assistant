package com.assistant.feature.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.data.models.download.DownloadWaitReason
import com.assistant.data.models.install.ModelInstallState
import com.assistant.data.models.install.ModelInstaller
import com.assistant.domain.common.ProcessingProgress
import com.assistant.domain.common.ProcessingStage
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.setup.DeviceCheck
import com.assistant.domain.setup.DeviceChecks
import com.assistant.domain.setup.SetupIssue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SetupRowStatus { INSTALLED, WAITING, DOWNLOADING, CHECKING, FAILED, CANNOT_RUN }

/** One model of the recommended set and where it stands (PLAN.md U1c). */
data class SetupRow(
    val role: ModelRole,
    val name: String,
    val sizeBytes: Long,
    val status: SetupRowStatus,
    /** The model's own steps (download, check), shown with the shared steps component. Null when not started or installed. */
    val progress: ProcessingProgress? = null,
    /** 0 to 1 while downloading, or null when no size is known. */
    val fraction: Float? = null,
    val waitReason: DownloadWaitReason? = null,
    val failure: String? = null,
    /** The catalog entry to start again; null for an installed row or one the device cannot run. */
    val model: CatalogModel? = null
)

data class SetupUiState(
    val isLoading: Boolean = true,
    val check: DeviceCheck? = null,
    val rows: List<SetupRow> = emptyList(),
    /** Wi-Fi only unless the user turns it off (PLAN.md U1c). */
    val wifiOnly: Boolean = true
) {
    val isBusy: Boolean get() = rows.any { it.status == SetupRowStatus.DOWNLOADING || it.status == SetupRowStatus.CHECKING }
    val isDone: Boolean get() = rows.isNotEmpty() && rows.none { it.status != SetupRowStatus.INSTALLED && it.status != SetupRowStatus.CANNOT_RUN }
    val hasFailure: Boolean get() = rows.any { it.status == SetupRowStatus.FAILED }

    /** The microphone test turns speech into words, so it waits for the speech model (PLAN.md U1d). */
    val canTestMicrophone: Boolean
        get() = rows.any { it.role == ModelRole.ASR && it.status == SetupRowStatus.INSTALLED }

    /** Models that can be started now: not installed, not running, not unable to run. */
    val startable: List<CatalogModel>
        get() = rows.filter { it.status == SetupRowStatus.WAITING || it.status == SetupRowStatus.FAILED }.mapNotNull { it.model }
}

/**
 * The setup step: the recommended set with its total size, one Install, and for each model its
 * steps, retry and cancel (PLAN.md U1c). It reads the device and the installer and starts nothing
 * until the user taps Install, so nothing is downloaded on its own (Hard Rule 1).
 */
@HiltViewModel
class SetupViewModel @Inject constructor(
    private val modelRepository: ModelRepository,
    private val installer: ModelInstaller,
    private val deviceProfile: DeviceProfile
) : ViewModel() {

    private val wifiOnly = MutableStateFlow(true)
    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val catalog = modelRepository.getCatalog().first()
            // Picks up a download the system kept running while the app was closed.
            installer.recover(catalog)
            combine(modelRepository.getInstalledModels(), installer.states, wifiOnly) { installed, states, wifi ->
                val free = modelRepository.getStorageStats().freeBytes
                build(catalog, installed, states, wifi, free)
            }.collect { state -> _uiState.value = state }
        }
    }

    private fun build(
        catalog: List<CatalogModel>,
        installed: List<InstalledModel>,
        states: Map<String, ModelInstallState>,
        wifi: Boolean,
        freeBytes: Long
    ): SetupUiState {
        val usable = installed.filter { it.status == ModelStatus.INSTALLED }
        val check = DeviceChecks.check(catalog, usable.map { it.role }.toSet(), deviceProfile.totalRamMb, freeBytes)
        return SetupUiState(isLoading = false, check = check, rows = rows(check, usable, states), wifiOnly = wifi)
    }

    fun setWifiOnly(value: Boolean) {
        wifiOnly.value = value
    }

    /** Starts every model of the set that is not installed and not running. */
    fun install() {
        val state = _uiState.value
        if (state.check?.issues?.any { it is SetupIssue.NotEnoughSpace } == true) return
        state.startable.forEach { model ->
            installer.dismissFailure(model.id)
            installer.start(model, state.wifiOnly)
        }
    }

    fun retry(model: CatalogModel) {
        installer.dismissFailure(model.id)
        installer.start(model, _uiState.value.wifiOnly)
    }

    fun cancel(model: CatalogModel) = installer.cancel(model)

    internal companion object {
        fun rows(check: DeviceCheck, usable: List<InstalledModel>, states: Map<String, ModelInstallState>): List<SetupRow> =
            DeviceChecks.RECOMMENDED_ROLES.mapNotNull { role ->
                val have = usable.firstOrNull { it.role == role || (role == ModelRole.CHAT && it.role == ModelRole.CHAT_FALLBACK) }
                val toInstall = check.toInstall.firstOrNull { it.role == role }
                val cannot = check.issues.filterIsInstance<SetupIssue.CannotRun>().firstOrNull { it.model.role == role }
                when {
                    have != null -> SetupRow(role, have.displayName, have.sizeBytes, SetupRowStatus.INSTALLED)
                    toInstall != null -> rowFor(toInstall, states[toInstall.id])
                    cannot != null -> SetupRow(role, cannot.model.displayName, cannot.model.sizeBytes, SetupRowStatus.CANNOT_RUN)
                    else -> null
                }
            }

        private fun rowFor(model: CatalogModel, state: ModelInstallState?): SetupRow {
            val plan = ProcessingProgress.of(ProcessingProgress.MODEL_SETUP)
            val base = SetupRow(model.role, model.displayName, model.sizeBytes, SetupRowStatus.WAITING, model = model)
            return when (state) {
                null -> base
                is ModelInstallState.Downloading -> base.copy(
                    status = SetupRowStatus.DOWNLOADING,
                    progress = plan.start(ProcessingStage.DOWNLOADING_MODEL),
                    fraction = state.totalBytes.takeIf { it > 0 }?.let { (state.bytesDownloaded.toFloat() / it).coerceIn(0f, 1f) },
                    waitReason = state.waitReason
                )
                is ModelInstallState.Verifying -> base.copy(
                    status = SetupRowStatus.CHECKING,
                    progress = plan.start(ProcessingStage.CHECKING_MODEL)
                )
                is ModelInstallState.Failed -> base.copy(
                    status = SetupRowStatus.FAILED,
                    // Which step failed is not recorded by the installer: a checksum or load failure
                    // comes after the download, a download failure before it.
                    progress = plan.start(ProcessingStage.DOWNLOADING_MODEL).fail(),
                    failure = state.message
                )
            }
        }
    }
}
