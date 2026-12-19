package com.assistant.feature.practicehub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.isSatisfiedBy
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PracticeHubUiState(
    val hasChatModel: Boolean = false,
    val isLoading: Boolean = true,
    /** The first language's name when it has a lens profile (P3.3); null hides the lens row. */
    val lensLanguage: String? = null
)

/** Practice tab (M10 Task 9, decision 28): which modes can run, and whether the lens is on. */
@HiltViewModel
class PracticeHubViewModel @Inject constructor(
    modelRepository: ModelRepository,
    profileRepository: UserProfileRepository? = null
) : ViewModel() {
    val uiState: StateFlow<PracticeHubUiState> = combine(
        modelRepository.getInstalledModels(),
        profileRepository?.getProfileFlow() ?: flowOf(null)
    ) { models, profile ->
        val installed = models.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet()
        val communication = ProfilePreferences.communicationProfile(profile?.preferencesJson ?: "{}")
        PracticeHubUiState(
            hasChatModel = ModelRole.CHAT.isSatisfiedBy(installed),
            isLoading = false,
            lensLanguage = communication.knownNativeLanguage?.name?.takeIf { communication.lensAvailable }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeHubUiState())
}
