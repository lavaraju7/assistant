package com.assistant.feature.practicehub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.isSatisfiedBy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PracticeHubUiState(val hasChatModel: Boolean = false, val isLoading: Boolean = true)

/** Practice tab (M10 Task 9, decision 28): only needs to know which modes can run. */
@HiltViewModel
class PracticeHubViewModel @Inject constructor(modelRepository: ModelRepository) : ViewModel() {
    val uiState: StateFlow<PracticeHubUiState> = modelRepository.getInstalledModels()
        .map { models ->
            val installed = models.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet()
            PracticeHubUiState(hasChatModel = ModelRole.CHAT.isSatisfiedBy(installed), isLoading = false)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeHubUiState())
}
