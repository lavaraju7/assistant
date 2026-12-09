package com.assistant.feature.packs

import com.assistant.R
import com.assistant.ui.UiText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Presentation model grouping all installed versions of a coaching pack by id (F9, ARCHITECTURE.md section 12).
 */
data class PackGroupUi(
    val id: String,
    val name: String,
    val description: String,
    val isBuiltIn: Boolean,
    val activeVersion: String?,
    val currentPack: CoachingPack,
    val allVersions: List<CoachingPack>,
    val isActive: Boolean = activeVersion != null
)

data class CoachingPacksUiState(
    val packGroups: List<PackGroupUi> = emptyList(),
    val activePackId: String? = null,
    val activePackVersion: String? = null,
    val selectedPackDetails: CoachingPack? = null,
    val selectedPackForVersions: PackGroupUi? = null,
    val userMessage: UiText? = null,
    val errorMessage: UiText? = null,
    val isLoading: Boolean = true
)

@HiltViewModel
class CoachingPacksViewModel @Inject constructor(
    private val coachingPackRepository: CoachingPackRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CoachingPacksUiState())
    val uiState: StateFlow<CoachingPacksUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                coachingPackRepository.getInstalledPacks(),
                coachingPackRepository.getActivePack()
            ) { installed, active ->
                val activeId = active?.id
                val activeVer = active?.version
                val builtInIds = BuiltInPacks.ALL_BUILT_IN_PACKS.map { it.id }.toSet()

                val groups = installed.groupBy { it.id }.map { (id, packs) ->
                    val sortedVersions = packs.sortedWith { a, b -> compareSemver(b.version, a.version) }
                    val activeVersionPack = packs.firstOrNull { it.id == activeId && it.version == activeVer }
                    val displayPack = activeVersionPack ?: sortedVersions.first()
                    val isBuiltIn = id in builtInIds

                    PackGroupUi(
                        id = id,
                        name = displayPack.name,
                        description = displayPack.description,
                        isBuiltIn = isBuiltIn,
                        activeVersion = activeVersionPack?.version,
                        currentPack = displayPack,
                        allVersions = sortedVersions,
                        isActive = activeVersionPack != null
                    )
                }.sortedWith(
                    compareByDescending<PackGroupUi> { it.isActive }
                        .thenBy { it.name }
                )

                val updatedSelectedForVersions = _uiState.value.selectedPackForVersions?.let { sel ->
                    groups.firstOrNull { it.id == sel.id }
                }

                _uiState.update { current ->
                    current.copy(
                        packGroups = groups,
                        activePackId = activeId,
                        activePackVersion = activeVer,
                        selectedPackForVersions = updatedSelectedForVersions,
                        isLoading = false
                    )
                }
            }.collect {}
        }
    }

    fun activatePack(id: String, version: String) {
        viewModelScope.launch {
            when (val result = coachingPackRepository.setActivePack(id, version)) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            userMessage = UiText.of(R.string.packs_msg_active_updated),
                            errorMessage = null
                        )
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = UiText.Plain(result.message),
                            userMessage = null
                        )
                    }
                }
            }
        }
    }

    fun importPack(jsonContent: String) {
        viewModelScope.launch {
            when (val result = coachingPackRepository.installPack(jsonContent)) {
                is DomainResult.Success -> {
                    val pack = result.data
                    _uiState.update {
                        it.copy(
                            userMessage = UiText.of(R.string.packs_msg_imported, pack.name, pack.version),
                            errorMessage = null
                        )
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = UiText.Plain(result.message),
                            userMessage = null
                        )
                    }
                }
            }
        }
    }

    fun deletePack(id: String, version: String) {
        viewModelScope.launch {
            when (val result = coachingPackRepository.deletePack(id, version)) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            userMessage = UiText.of(R.string.packs_msg_deleted),
                            errorMessage = null
                        )
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = UiText.Plain(result.message),
                            userMessage = null
                        )
                    }
                }
            }
        }
    }

    fun showPackDetails(pack: CoachingPack) {
        _uiState.update { it.copy(selectedPackDetails = pack) }
    }

    fun hidePackDetails() {
        _uiState.update { it.copy(selectedPackDetails = null) }
    }

    fun showVersionHistory(packGroup: PackGroupUi) {
        _uiState.update { it.copy(selectedPackForVersions = packGroup) }
    }

    fun hideVersionHistory() {
        _uiState.update { it.copy(selectedPackForVersions = null) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(userMessage = null, errorMessage = null) }
    }

    companion object {
        fun compareSemver(v1: String, v2: String): Int {
            val p1 = v1.trim().removePrefix("v").split('.').mapNotNull { it.toIntOrNull() }
            val p2 = v2.trim().removePrefix("v").split('.').mapNotNull { it.toIntOrNull() }
            val maxLen = maxOf(p1.size, p2.size)
            for (i in 0 until maxLen) {
                val num1 = p1.getOrElse(i) { 0 }
                val num2 = p2.getOrElse(i) { 0 }
                if (num1 != num2) return num1.compareTo(num2)
            }
            return v1.compareTo(v2)
        }
    }
}
