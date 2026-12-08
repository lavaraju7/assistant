package com.assistant.feature.goals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.DomainResult
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LearningPrioritiesUiState(
    val preferences: LearningPreferences = LearningPreferences.DEFAULT,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val errorMessage: String? = null
)

/** Edits and saves the user's learning priorities (M10 Task 8, SPEC.md H1). */
@HiltViewModel
class LearningPrioritiesViewModel @Inject constructor(
    private val repository: LearningPreferencesRepository
) : ViewModel(), LearningPrioritiesActions {

    private val _uiState = MutableStateFlow(LearningPrioritiesUiState())
    val uiState: StateFlow<LearningPrioritiesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repository.get() ?: LearningPreferences.DEFAULT
            _uiState.update { it.copy(preferences = saved, isLoading = false) }
        }
    }

    override fun onTrackEnabledChanged(track: LearningTrack, enabled: Boolean) =
        edit { it.withTrackEnabled(track, enabled) }

    override fun onCommunicationShareChanged(percent: Int) =
        edit { it.withWeight(LearningTrack.COMMUNICATION, percent) }

    override fun onObjectiveChanged(objective: LearningObjective, selected: Boolean) =
        edit { it.withObjective(objective, selected) }

    override fun onPreferredMinutesChanged(track: LearningTrack, minutes: Int) =
        edit { it.withPreferredMinutes(track, minutes) }

    fun save() {
        val preferences = _uiState.value.preferences
        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.save(preferences)) {
                is DomainResult.Success -> _uiState.update { it.copy(isSaving = false, isSaved = true) }
                is DomainResult.Failure -> _uiState.update { it.copy(isSaving = false, errorMessage = result.message) }
            }
        }
    }

    private fun edit(change: (LearningPreferences) -> LearningPreferences) {
        _uiState.update { it.copy(preferences = change(it.preferences), isSaved = false, errorMessage = null) }
    }
}
