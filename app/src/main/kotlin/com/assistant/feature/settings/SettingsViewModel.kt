package com.assistant.feature.settings

import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.speech.live.LiveCoachLevel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.DomainResult
import com.assistant.domain.profile.PersonalDataManager
import com.assistant.domain.profile.ThemeChoice
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.metrics.FillerLexicon
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.profile.UsualSpeaking
import com.assistant.domain.profile.usualSpeaking
import com.assistant.domain.speech.RecordingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.OutputStream
import javax.inject.Inject

data class SettingsUiState(
    val name: String = "",
    val goals: String = "",
    val temperature: Float = ProfilePreferences.DEFAULT_TEMPERATURE,
    val contextLength: Int = ProfilePreferences.DEFAULT_CONTEXT_LENGTH,
    val fillerLexicon: FillerLexicon = FillerLexicon.DEFAULT,
    val audioRetentionPolicy: AudioRetentionPolicy = AudioRetentionPolicy.KEEP_FOREVER,
    val liveCoachLevel: LiveCoachLevel = LiveCoachLevel.GENTLE,
    val liveCoachVibration: Boolean = false,
    val themeChoice: ThemeChoice = ThemeChoice.DEFAULT,
    /** Recording's focus mode, also switchable on the recording screen (DESIGN-SPEC.md 6.3). */
    val focusMode: Boolean = false,
    /** The user's pace and filler targets (decision 119). */
    val speakingTargets: SpeakingTargets = SpeakingTargets.DEFAULT,
    /** The user's usual pace and filler rate, shown beside the targets; null until 5 recordings are measured. */
    val usualSpeaking: UsualSpeaking? = null,
    val isSaved: Boolean = false,
    val isExporting: Boolean = false,
    val exportStatusMessage: UiText? = null,
    val isReset: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val speechSettingsRepository: SpeechSettingsRepository,
    private val personalDataManager: PersonalDataManager,
    private val recordingRepository: RecordingRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            if (profile != null) {
                val settings = ProfilePreferences.generationSettings(profile.preferencesJson)
                _uiState.update {
                    it.copy(
                        name = profile.name,
                        goals = profile.goals,
                        temperature = settings.temperature,
                        contextLength = settings.contextLength,
                        themeChoice = ProfilePreferences.themeChoice(profile.preferencesJson),
                        focusMode = ProfilePreferences.focusMode(profile.preferencesJson),
                        speakingTargets = ProfilePreferences.speakingTargets(profile.preferencesJson)
                    )
                }
            }
        }

        loadUsualSpeaking()

        viewModelScope.launch {
            speechSettingsRepository.fillerLexicon.collect { lexicon ->
                _uiState.update { it.copy(fillerLexicon = lexicon) }
            }
        }

        viewModelScope.launch {
            speechSettingsRepository.audioRetentionPolicy.collect { policy ->
                _uiState.update { it.copy(audioRetentionPolicy = policy) }
            }
        }

        viewModelScope.launch {
            speechSettingsRepository.liveCoachLevel.collect { level ->
                _uiState.update { it.copy(liveCoachLevel = level) }
            }
        }

        viewModelScope.launch {
            speechSettingsRepository.liveCoachVibration.collect { enabled ->
                _uiState.update { it.copy(liveCoachVibration = enabled) }
            }
        }
    }

    fun onNameChanged(name: String) {
        _uiState.update { it.copy(name = name, isSaved = false) }
    }

    fun onGoalsChanged(goals: String) {
        _uiState.update { it.copy(goals = goals, isSaved = false) }
    }

    fun onTemperatureChanged(temperature: Float) {
        _uiState.update { it.copy(temperature = temperature) }
        saveGenerationSettings()
    }

    fun onContextLengthChanged(contextLength: Int) {
        _uiState.update { it.copy(contextLength = contextLength) }
        saveGenerationSettings()
    }

    fun setAudioRetentionPolicy(policy: AudioRetentionPolicy) {
        viewModelScope.launch {
            speechSettingsRepository.setAudioRetentionPolicy(policy)
        }
    }

    fun setLiveCoachLevel(level: LiveCoachLevel) {
        viewModelScope.launch { speechSettingsRepository.setLiveCoachLevel(level) }
    }

    fun setLiveCoachVibration(enabled: Boolean) {
        viewModelScope.launch { speechSettingsRepository.setLiveCoachVibration(enabled) }
    }

    fun addUnambiguousFiller(word: String) {
        viewModelScope.launch {
            speechSettingsRepository.addUnambiguousFiller(word)
        }
    }

    fun addContextDependentFiller(phrase: String) {
        viewModelScope.launch {
            speechSettingsRepository.addContextDependentFiller(phrase)
        }
    }

    fun removeFiller(phrase: String) {
        viewModelScope.launch {
            speechSettingsRepository.removeFiller(phrase)
        }
    }

    fun resetFillerLexicon() {
        viewModelScope.launch {
            speechSettingsRepository.resetFillerLexicon()
        }
    }

    /** The theme is kept as soon as it is chosen, and the activity restyles from the stored value. */
    fun onThemeChosen(choice: ThemeChoice) {
        _uiState.update { it.copy(themeChoice = choice) }
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(
                    preferencesJson = ProfilePreferences.withThemeChoice(current.preferencesJson, choice),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    fun onFocusModeChosen(on: Boolean) {
        _uiState.update { it.copy(focusMode = on) }
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(
                    preferencesJson = ProfilePreferences.withFocusMode(current.preferencesJson, on),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    /** While a slider moves: shown at once, kept by [saveSpeakingTargets] when the slider is let go. */
    fun onSpeakingTargetsChanged(paceMin: Double, paceMax: Double, fillersMax: Double) {
        _uiState.update { it.copy(speakingTargets = SpeakingTargets.coerced(paceMin, paceMax, fillersMax)) }
    }

    fun saveSpeakingTargets() {
        val targets = _uiState.value.speakingTargets
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(
                    preferencesJson = ProfilePreferences.withSpeakingTargets(current.preferencesJson, targets),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    fun resetSpeakingTargets() {
        _uiState.update { it.copy(speakingTargets = SpeakingTargets.DEFAULT) }
        saveSpeakingTargets()
    }

    private fun loadUsualSpeaking() {
        val recordings = recordingRepository ?: return
        viewModelScope.launch {
            val usual = try {
                recordings.usualSpeaking()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _uiState.update { it.copy(usualSpeaking = usual) }
        }
    }

    /** The generation settings sit under Advanced with no Save button, so a change is kept at once. */
    private fun saveGenerationSettings() {
        val state = _uiState.value
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(
                    preferencesJson = ProfilePreferences.withGenerationSettings(
                        current.preferencesJson,
                        ProfilePreferences.GenerationSettings(state.temperature, state.contextLength)
                    ),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    fun saveProfile() {
        viewModelScope.launch {
            val state = _uiState.value
            profileRepository.updateProfile { current ->
                current.copy(
                    name = state.name.trim(),
                    goals = state.goals.trim(),
                    preferencesJson = ProfilePreferences.withGenerationSettings(
                        current.preferencesJson,
                        ProfilePreferences.GenerationSettings(state.temperature, state.contextLength)
                    ),
                    updatedAt = System.currentTimeMillis()
                )
            }
            _uiState.update { it.copy(isSaved = true) }
        }
    }

    fun exportAllData(openOutputStream: () -> OutputStream?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportStatusMessage = null) }
            val stream = openOutputStream()
            if (stream == null) {
                _uiState.update {
                    it.copy(isExporting = false, exportStatusMessage = UiText.of(R.string.settings_export_cannot_open))
                }
                return@launch
            }
            val result = stream.use { personalDataManager.exportAllToZip(it) }
            val message = when (result) {
                is DomainResult.Success -> {
                    val s = result.data
                    UiText.of(R.string.settings_export_done, s.sessionCount, s.recordingCount, s.assessmentCount, s.documentCount)
                }
                is DomainResult.Failure -> UiText.Plain(result.message)
            }
            _uiState.update { it.copy(isExporting = false, exportStatusMessage = message) }
        }
    }

    fun resetAllData(onComplete: () -> Unit) {
        viewModelScope.launch {
            personalDataManager.deleteEverything()
            _uiState.update { it.copy(isReset = true) }
            onComplete()
        }
    }
}
