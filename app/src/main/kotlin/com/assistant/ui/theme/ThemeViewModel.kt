package com.assistant.ui.theme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.ThemeChoice
import com.assistant.domain.profile.UserProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The stored light or dark choice, for the activity that sets the theme (PLAN.md U5b). */
@HiltViewModel
class ThemeViewModel @Inject constructor(profiles: UserProfileRepository) : ViewModel() {
    val choice: StateFlow<ThemeChoice> = profiles.getProfileFlow()
        .map { profile -> profile?.let { ProfilePreferences.themeChoice(it.preferencesJson) } ?: ThemeChoice.DEFAULT }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeChoice.DEFAULT)
}
