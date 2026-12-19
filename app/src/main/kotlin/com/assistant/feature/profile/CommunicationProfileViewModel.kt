package com.assistant.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.profile.CommunicationProfile
import com.assistant.domain.profile.EnglishExperience
import com.assistant.domain.profile.EnglishUse
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.SpeakingGoal
import com.assistant.domain.profile.UserProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Edits the "About your English" answers after onboarding. Every change is saved at once as one
 * atomic read-modify-write of the profile (PRAGMA_FINDINGS F19), so there is no Save button and a
 * half-edited profile cannot be lost.
 */
@HiltViewModel
class CommunicationProfileViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository
) : ViewModel(), CommunicationProfileActions {

    val profile: StateFlow<CommunicationProfile> = profileRepository.getProfileFlow()
        .map { ProfilePreferences.communicationProfile(it?.preferencesJson ?: "{}") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CommunicationProfile())

    override fun onNativeLanguageChanged(code: String?) = edit { it.withNativeLanguage(code) }
    override fun onOtherLanguageChanged(code: String, selected: Boolean) = edit { it.withOtherLanguage(code, selected) }
    override fun onEnglishExperienceChanged(experience: EnglishExperience?) = edit { it.copy(englishExperience = experience) }
    override fun onEnglishUseChanged(use: EnglishUse, selected: Boolean) = edit { it.withEnglishUse(use, selected) }
    override fun onSpeakingGoalChanged(goal: SpeakingGoal, selected: Boolean) = edit { it.withSpeakingGoal(goal, selected) }

    private fun edit(change: (CommunicationProfile) -> CommunicationProfile) {
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                val updated = change(ProfilePreferences.communicationProfile(current.preferencesJson))
                current.copy(
                    preferencesJson = ProfilePreferences.withCommunicationProfile(current.preferencesJson, updated),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }
}
