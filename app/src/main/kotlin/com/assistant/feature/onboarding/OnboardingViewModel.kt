package com.assistant.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.common.FocusArea
import com.assistant.domain.profile.CommunicationProfile
import com.assistant.domain.profile.EnglishExperience
import com.assistant.domain.profile.EnglishUse
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.SpeakingGoal
import com.assistant.feature.goals.LearningPrioritiesActions
import com.assistant.feature.profile.CommunicationProfileActions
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
    /** Step 3 (P3.1): what the user says about their English. Every answer is optional. */
    val about: CommunicationProfile = CommunicationProfile(),
    /** Step 4 (M10 Task 8): every area on by default, split never forced to be equal. */
    val priorities: LearningPreferences = LearningPreferences.DEFAULT,
    val isComplete: Boolean = false,
    val canProceed: Boolean = false
)

/** The onboarding steps: welcome, name, about your English, priorities, models. */
const val LAST_STEP = 5

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null
) : ViewModel(), LearningPrioritiesActions, CommunicationProfileActions {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val existing = profileRepository.getProfile()
            if (existing != null) {
                // Not finished: pick up where the user left off, because the app may have been
                // killed in between (PLAN.md U1a). The answers are saved each time a step is left.
                val resume = !existing.isOnboarded
                val saved = if (resume) learningPreferencesRepository?.get() else null
                _uiState.update {
                    it.copy(
                        name = existing.name,
                        goals = existing.goals,
                        isComplete = existing.isOnboarded,
                        canProceed = existing.name.isNotBlank(),
                        step = if (resume) ProfilePreferences.onboardingStep(existing.preferencesJson).coerceAtMost(LAST_STEP) else it.step,
                        about = if (resume) ProfilePreferences.communicationProfile(existing.preferencesJson) else it.about,
                        priorities = saved ?: it.priorities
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

    override fun onNativeLanguageChanged(code: String?) = editAbout { it.withNativeLanguage(code) }

    override fun onOtherLanguageChanged(code: String, selected: Boolean) = editAbout { it.withOtherLanguage(code, selected) }

    override fun onEnglishExperienceChanged(experience: EnglishExperience?) = editAbout { it.copy(englishExperience = experience) }

    override fun onEnglishUseChanged(use: EnglishUse, selected: Boolean) = editAbout { it.withEnglishUse(use, selected) }

    override fun onSpeakingGoalChanged(goal: SpeakingGoal, selected: Boolean) = editAbout { it.withSpeakingGoal(goal, selected) }

    private fun editAbout(change: (CommunicationProfile) -> CommunicationProfile) {
        _uiState.update { it.copy(about = change(it.about)) }
    }

    override fun onAreaEnabledChanged(area: FocusArea, enabled: Boolean) =
        editPriorities { it.withAreaEnabled(area, enabled) }

    override fun onAreaShareChanged(area: FocusArea, percent: Int) =
        editPriorities { it.withWeight(area, percent) }

    override fun onObjectiveChanged(objective: LearningObjective, selected: Boolean) =
        editPriorities { it.withObjective(objective, selected) }

    override fun onPreferredMinutesChanged(area: FocusArea, minutes: Int) =
        editPriorities { it.withPreferredMinutes(area, minutes) }

    private fun editPriorities(change: (LearningPreferences) -> LearningPreferences) {
        _uiState.update { it.copy(priorities = change(it.priorities)) }
    }

    fun nextStep() {
        _uiState.update { it.copy(step = minOf(it.step + 1, LAST_STEP)) }
        saveDraft()
    }

    fun previousStep() {
        _uiState.update { it.copy(step = maxOf(1, it.step - 1)) }
        saveDraft()
    }

    /**
     * Keeps what has been entered so far, so a killed app resumes at this step. The profile row stays
     * "not onboarded" until [completeOnboarding]; the priorities go to their own store once their
     * step is passed, and an invalid split is refused there, so the defaults come back on resume.
     */
    private fun saveDraft() {
        val state = _uiState.value
        viewModelScope.launch {
            // Once the priorities step is behind the user. Saving earlier would make the defaults look chosen.
            if (state.step >= LAST_STEP) learningPreferencesRepository?.save(state.priorities)
            profileRepository.updateProfile { current ->
                if (current.isOnboarded) {
                    current
                } else {
                    current.copy(
                        name = state.name.trim(),
                        goals = state.goals.trim(),
                        preferencesJson = ProfilePreferences.withOnboardingStep(
                            ProfilePreferences.withCommunicationProfile(current.preferencesJson, state.about),
                            state.step
                        ),
                        updatedAt = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    fun completeOnboarding(onSuccess: () -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            // Saved before the profile is marked onboarded. The editor keeps them valid; if they were
            // ever refused, the user would see the defaults and could set them again from Profile.
            learningPreferencesRepository?.save(state.priorities)
            // One read-modify-write, so settings already stored (recording consent) are kept.
            profileRepository.updateProfile { current ->
                current.copy(
                    id = 1,
                    name = state.name.trim(),
                    goals = state.goals.trim(),
                    preferencesJson = ProfilePreferences.withCommunicationProfile(current.preferencesJson, state.about),
                    isOnboarded = true,
                    updatedAt = System.currentTimeMillis()
                )
            }
            _uiState.update { it.copy(isComplete = true) }
            onSuccess()
        }
    }
}
