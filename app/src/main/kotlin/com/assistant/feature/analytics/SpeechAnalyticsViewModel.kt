package com.assistant.feature.analytics

import com.assistant.R
import com.assistant.ui.UiText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.SpeechReport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SpeechAnalyticsUiState(
    val recording: RecordingItem? = null,
    val words: List<AsrWord> = emptyList(),
    val report: SpeechReport? = null,
    val isLoading: Boolean = true,
    val errorMessage: UiText? = null,
    val selectedMetricConfidence: Measured<*>? = null
)

@HiltViewModel
class SpeechAnalyticsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val recordingRepository: RecordingRepository
) : ViewModel() {

    val recordingId: String? = savedStateHandle["recordingId"]

    private val _uiState = MutableStateFlow(SpeechAnalyticsUiState())
    val uiState: StateFlow<SpeechAnalyticsUiState> = _uiState.asStateFlow()

    init {
        loadAnalytics()
    }

    fun loadAnalytics() {
        val id = recordingId
        if (id == null) {
            _uiState.update { it.copy(isLoading = false, errorMessage = UiText.of(R.string.analytics_error_recording_missing)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val recording = recordingRepository.getRecording(id)
            val words = recordingRepository.getTranscriptWords(id)
            val report = recordingRepository.getSpeechReport(id)

            if (report == null) {
                _uiState.update {
                    it.copy(
                        recording = recording,
                        words = words,
                        isLoading = false,
                        errorMessage = UiText.of(R.string.analytics_error_report_not_found)
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        recording = recording,
                        words = words,
                        report = report,
                        isLoading = false
                    )
                }
            }
        }
    }

    fun showConfidenceDetails(measured: Measured<*>) {
        _uiState.update { it.copy(selectedMetricConfidence = measured) }
    }

    fun dismissConfidenceDetails() {
        _uiState.update { it.copy(selectedMetricConfidence = null) }
    }
}
