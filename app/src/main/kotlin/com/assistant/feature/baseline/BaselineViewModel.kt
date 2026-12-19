package com.assistant.feature.baseline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.baseline.BaselineReport
import com.assistant.domain.baseline.BaselineTaskStatus
import com.assistant.domain.baseline.EarlyMeasures
import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.baseline.BaselineProgress
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.lens.LanguageProfileRepository
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.R
import com.assistant.ui.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BaselineUiState(
    val isLoading: Boolean = true,
    val progress: BaselineProgress = BaselineProgress.from(emptyList()),
    /** The five tasks of the round on show: the one under way, or else the latest finished one. */
    val tasks: List<BaselineTaskStatus> = emptyList(),
    /** For the latest finished round; null until one is finished. */
    val report: BaselineReport.Ready? = null,
    /** Provisional measurements of the round under way, labelled as such and never ranked. */
    val early: EarlyMeasures? = null,
    val isRepeatDue: Boolean = false,
    val errorMessage: UiText? = null,
    /** AI-judged skills the user's language profile relates to (P3.3, NL5); null when the lens is off. */
    val nativeLanguageHint: NativeLanguageHint? = null
)

/** Tags AI weaknesses in [dimensionKeys] as a possible native-language influence. */
data class NativeLanguageHint(val languageName: String, val dimensionKeys: Set<String>)

/**
 * The baseline screen (P3.1). It only reads: starting a task opens Practice, and the AI review of
 * a recording is the ordinary evaluation screen, so nothing here can start a long model run by itself.
 */
@HiltViewModel
class BaselineViewModel @Inject constructor(
    private val learningRepository: LearningRepository,
    private val loadBaseline: LoadBaselineUseCase,
    private val profileRepository: UserProfileRepository? = null,
    private val languageProfiles: LanguageProfileRepository? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis

    private val _uiState = MutableStateFlow(BaselineUiState())
    val uiState: StateFlow<BaselineUiState> = _uiState.asStateFlow()

    init {
        collectNativeLanguageHint()
        viewModelScope.launch {
            learningRepository.getExerciseAttemptsFlow().collect { attempts ->
                try {
                    val state = loadBaseline.load(attempts)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            progress = state.progress,
                            tasks = state.tasks,
                            report = state.report,
                            early = state.early,
                            isRepeatDue = state.progress.isRepeatDue(clock()),
                            errorMessage = null
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = UiText.of(R.string.baseline_error_loading))
                    }
                }
            }
        }
    }

    private fun collectNativeLanguageHint() {
        val profiles = profileRepository ?: return
        val languages = languageProfiles ?: return
        viewModelScope.launch {
            profiles.getProfileFlow().collect { profile ->
                val communication = ProfilePreferences.communicationProfile(profile?.preferencesJson ?: "{}")
                val hint = try {
                    val code = communication.nativeLanguage?.takeIf { communication.lensAvailable }
                    val languageProfile = code?.let { languages.profileFor(it) }
                    val name = communication.knownNativeLanguage?.name
                    if (languageProfile == null || name == null) null else NativeLanguageHint(
                        languageName = name,
                        dimensionKeys = languageProfile.aiDimensionKeys()
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                _uiState.update { it.copy(nativeLanguageHint = hint) }
            }
        }
    }

    /** Called when the screen comes back into view, because an evaluation may have been stored meanwhile. */
    fun refresh() {
        viewModelScope.launch {
            try {
                val attempts = learningRepository.getExerciseAttemptsFlow().first()
                val state = loadBaseline.load(attempts)
                _uiState.update {
                    it.copy(tasks = state.tasks, report = state.report, early = state.early, progress = state.progress, isRepeatDue = state.progress.isRepeatDue(clock()))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The collector above reports a load failure; a failed refresh leaves what is shown.
            }
        }
    }
}
