package com.assistant.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val step: Int = 1,
    val name: String = "",
    val goals: String = "",
    val isComplete: Boolean = false,
    val canProceed: Boolean = false
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val existing = profileRepository.getProfile()
            if (existing != null) {
                _uiState.update {
                    it.copy(
                        name = existing.name,
                        goals = existing.goals,
                        isComplete = existing.isOnboarded,
                        canProceed = existing.name.isNotBlank()
                    )
                }
            }
        }
    }

    fun onNameChanged(name: String) {
        _uiState.update {
            it.copy(
                name = name,
                canProceed = name.isNotBlank()
            )
        }
    }

    fun onGoalsChanged(goals: String) {
        _uiState.update { it.copy(goals = goals) }
    }

    fun nextStep() {
        _uiState.update { it.copy(step = it.step + 1) }
    }

    fun previousStep() {
        _uiState.update { it.copy(step = maxOf(1, it.step - 1)) }
    }

    fun completeOnboarding(onSuccess: () -> Unit) {
        viewModelScope.launch {
            val profile = UserProfile(
                id = 1,
                name = _uiState.value.name.trim(),
                goals = _uiState.value.goals.trim(),
                isOnboarded = true,
                updatedAt = System.currentTimeMillis()
            )
            profileRepository.saveProfile(profile)
            _uiState.update { it.copy(isComplete = true) }
            onSuccess()
        }
    }
}
