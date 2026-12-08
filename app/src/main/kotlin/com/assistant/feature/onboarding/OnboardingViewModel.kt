package com.assistant.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningTrack
import com.assistant.domain.profile.UserProfile
import com.assistant.feature.goals.LearningPrioritiesActions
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
    /** Step 3 (M10 Task 8): both tracks on by default, split never forced to be equal. */
    val priorities: LearningPreferences = LearningPreferences.DEFAULT,
    val isComplete: Boolean = false,
    val canProceed: Boolean = false
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null
) : ViewModel(), LearningPrioritiesActions {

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
        // Other screens (the bottom bar) read isComplete from their own instance, so it must follow
        // the stored profile, not just this instance's own completeOnboarding call.
        viewModelScope.launch {
            profileRepository.getProfileFlow().collect { profile ->
                val onboarded = profile?.isOnboarded == true
                if (onboarded != _uiState.value.isComplete) _uiState.update { it.copy(isComplete = onboarded) }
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

    override fun onTrackEnabledChanged(track: LearningTrack, enabled: Boolean) =
        editPriorities { it.withTrackEnabled(track, enabled) }

    override fun onCommunicationShareChanged(percent: Int) =
        editPriorities { it.withWeight(LearningTrack.COMMUNICATION, percent) }

    override fun onObjectiveChanged(objective: LearningObjective, selected: Boolean) =
        editPriorities { it.withObjective(objective, selected) }

    override fun onPreferredMinutesChanged(track: LearningTrack, minutes: Int) =
        editPriorities { it.withPreferredMinutes(track, minutes) }

    private fun editPriorities(change: (LearningPreferences) -> LearningPreferences) {
        _uiState.update { it.copy(priorities = change(it.priorities)) }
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
            // Saved before the profile is marked onboarded. The editor keeps them valid; if they were
            // ever refused, the user would see the defaults and could set them again from Profile.
            learningPreferencesRepository?.save(_uiState.value.priorities)
            profileRepository.saveProfile(profile)
            _uiState.update { it.copy(isComplete = true) }
            onSuccess()
        }
    }
}
