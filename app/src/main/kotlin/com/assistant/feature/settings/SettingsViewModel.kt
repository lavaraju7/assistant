package com.assistant.feature.settings

import com.assistant.domain.speech.live.LiveCoachLevel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.DomainResult
import com.assistant.domain.profile.PersonalDataManager
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.metrics.FillerLexicon
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.OutputStream
import javax.inject.Inject

data class SettingsUiState(
    val name: String = "",
    val goals: String = "",
    val temperature: Float = 0.7f,
    val contextLength: Int = 4096,
    val fillerLexicon: FillerLexicon = FillerLexicon.DEFAULT,
    val audioRetentionPolicy: AudioRetentionPolicy = AudioRetentionPolicy.KEEP_FOREVER,
    val liveCoachLevel: LiveCoachLevel = LiveCoachLevel.GENTLE,
    val liveCoachVibration: Boolean = false,
    val isSaved: Boolean = false,
    val isExporting: Boolean = false,
    val exportStatusMessage: String? = null,
    val isReset: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val speechSettingsRepository: SpeechSettingsRepository,
    private val personalDataManager: PersonalDataManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            if (profile != null) {
                var temp = 0.7f
                var ctx = 4096
                try {
                    val json = JSONObject(profile.preferencesJson)
                    temp = json.optDouble("temperature", 0.7).toFloat()
                    ctx = json.optInt("contextLength", 4096)
                } catch (_: Exception) {}

                _uiState.update {
                    it.copy(
                        name = profile.name,
                        goals = profile.goals,
                        temperature = temp,
                        contextLength = ctx
                    )
                }
            }
        }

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
        _uiState.update { it.copy(temperature = temperature, isSaved = false) }
    }

    fun onContextLengthChanged(contextLength: Int) {
        _uiState.update { it.copy(contextLength = contextLength, isSaved = false) }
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

    fun saveProfile() {
        viewModelScope.launch {
            val current = profileRepository.getProfile() ?: UserProfile(name = "", goals = "")
            val json = try {
                JSONObject(current.preferencesJson)
            } catch (_: Exception) {
                JSONObject()
            }
            json.put("temperature", _uiState.value.temperature.toDouble())
            json.put("contextLength", _uiState.value.contextLength)

            profileRepository.saveProfile(
                current.copy(
                    name = _uiState.value.name.trim(),
                    goals = _uiState.value.goals.trim(),
                    preferencesJson = json.toString(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            _uiState.update { it.copy(isSaved = true) }
        }
    }

    fun exportAllData(openOutputStream: () -> OutputStream?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportStatusMessage = null) }
            val stream = openOutputStream()
            if (stream == null) {
                _uiState.update {
                    it.copy(isExporting = false, exportStatusMessage = "Could not open destination file for export.")
                }
                return@launch
            }
            val result = stream.use { personalDataManager.exportAllToZip(it) }
            val message = when (result) {
                is DomainResult.Success -> {
                    val s = result.data
                    "Exported ${s.sessionCount} sessions, ${s.recordingCount} recordings, ${s.assessmentCount} assessments, and ${s.documentCount} documents."
                }
                is DomainResult.Failure -> result.message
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
