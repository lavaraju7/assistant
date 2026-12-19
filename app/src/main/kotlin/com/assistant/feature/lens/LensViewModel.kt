package com.assistant.feature.lens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.R
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.lens.LensReport
import com.assistant.domain.lens.LoadLensUseCase
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.ui.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.assistant.domain.lens.LensFinding
import com.assistant.domain.lens.LensFindings
import javax.inject.Inject

data class LensUiState(
    val isLoading: Boolean = true,
    /** The user's native language as listed, for the title; null when the lens is off. */
    val languageName: String? = null,
    /** Null when the lens is off (CC8): not answered, "not listed", or no valid profile. */
    val report: LensReport? = null,
    val errorMessage: UiText? = null
) {
    /** Each pattern as possible influence, evidence, confidence and exercise, possible ones first. */
    val findings: List<LensFinding> get() = report?.let(LensFindings::of).orEmpty()
}

/**
 * "Your English and <language>" (PLAN.md P3.3, NL5). Reads only: the read-aloud checks open in
 * Practice, and nothing here runs a model or changes a skill.
 */
@HiltViewModel
class LensViewModel @Inject constructor(
    profileRepository: UserProfileRepository,
    learningRepository: LearningRepository,
    private val loadLens: LoadLensUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(LensUiState())
    val uiState: StateFlow<LensUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                profileRepository.getProfileFlow(),
                learningRepository.getExerciseAttemptsFlow(),
                learningRepository.getSkillsFlow()
            ) { profile, attempts, skills -> Triple(profile, attempts, skills) }
                .collect { (profile, attempts, skills) ->
                    try {
                        val communication = ProfilePreferences.communicationProfile(profile?.preferencesJson ?: "{}")
                        val report = loadLens.load(communication, attempts, skills)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                languageName = communication.knownNativeLanguage?.name?.takeIf { report != null },
                                report = report,
                                errorMessage = null
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isLoading = false, errorMessage = UiText.of(R.string.lens_error_loading)) }
                    }
                }
        }
    }
}
