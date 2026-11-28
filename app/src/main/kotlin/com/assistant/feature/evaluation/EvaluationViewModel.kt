package com.assistant.feature.evaluation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.PackExercise
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.prompt.SpeechFactsContext
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.MetricConfidence
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EvaluationUiState(
    val assessment: AssessmentRecord? = null,
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val tokensGenerated: Int = 0,
    val errorMessage: String? = null,
    val userAnswer: String = "",
    val recordingId: String? = null,
    val turnId: String? = null,
    val activePackName: String = "",
    val recommendedExercise: PackExercise? = null,
    val feedbackQuality: EvidenceQuality = EvidenceQuality.UNRATED
)

@HiltViewModel
class EvaluationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val evaluateCommunicationUseCase: EvaluateCommunicationUseCase,
    private val evaluationRepository: EvaluationRepository,
    private val coachingPackRepository: CoachingPackRepository,
    private val recordingRepository: RecordingRepository,
    private val learningRepository: LearningRepository? = null
) : ViewModel() {

    val recordingId: String? = savedStateHandle["recordingId"]
    val turnId: String? = savedStateHandle["turnId"]
    val initialAnswerText: String? = savedStateHandle["answerText"]

    private val _uiState = MutableStateFlow(
        EvaluationUiState(
            recordingId = recordingId,
            turnId = turnId,
            userAnswer = initialAnswerText ?: ""
        )
    )
    val uiState: StateFlow<EvaluationUiState> = _uiState.asStateFlow()

    private var evaluationJob: Job? = null

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val activePack = coachingPackRepository.getActivePack().first()
            val packName = activePack?.name ?: "Communication Mastery"
            _uiState.update { it.copy(activePackName = packName) }

            // 1. Check if assessment is already persisted
            val existing = when {
                !recordingId.isNullOrBlank() -> evaluationRepository.getAssessmentsForRecording(recordingId).firstOrNull()
                !turnId.isNullOrBlank() -> evaluationRepository.getAssessmentsForTurn(turnId).firstOrNull()
                else -> null
            }

            if (existing != null) {
                val exercise = activePack?.exercises?.find { it.id == existing.report.exerciseId }
                _uiState.update {
                    it.copy(
                        assessment = existing,
                        recommendedExercise = exercise,
                        isLoading = false
                    )
                }
                return@launch
            }

            // 2. Fetch transcript if from a recording and answer text wasn't directly passed
            var answer = _uiState.value.userAnswer
            if (answer.isBlank() && !recordingId.isNullOrBlank()) {
                val words = recordingRepository.getTranscriptWords(recordingId)
                if (words.isNotEmpty()) {
                    answer = words.joinToString(" ") { it.word }
                    _uiState.update { it.copy(userAnswer = answer) }
                }
            }

            // 3. Auto-start evaluation if answer is present
            if (answer.isNotBlank()) {
                startEvaluation()
            }
        }
    }

    fun startEvaluation() {
        val answer = _uiState.value.userAnswer
        if (answer.isBlank()) {
            _uiState.update { it.copy(errorMessage = "No answer text provided to evaluate") }
            return
        }

        evaluationJob?.cancel()
        evaluationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    statusMessage = "Starting evaluation...",
                    tokensGenerated = 0
                )
            }

            var speechFacts: SpeechFactsContext? = null
            var asrLowConfidence = false

            val currentRecId = _uiState.value.recordingId
            if (!currentRecId.isNullOrBlank()) {
                val speechReport = recordingRepository.getSpeechReport(currentRecId)
                if (speechReport != null) {
                    speechFacts = SpeechFactsContext(
                        wpm = speechReport.pace.value.overallWpm,
                        pauseCount = speechReport.pauses.value.count,
                        fillerCount = speechReport.fluency.value.fillersCount
                    )
                    asrLowConfidence = speechReport.pace.confidence == MetricConfidence.LOW
                }
            }

            val request = EvaluationRequest(
                userAnswer = answer,
                turnId = _uiState.value.turnId,
                recordingId = currentRecId,
                speechFacts = speechFacts,
                asrConfidenceLow = asrLowConfidence
            )

            evaluateCommunicationUseCase.execute(request).collect { progress ->
                when (progress) {
                    is EvaluationProgress.Starting -> {
                        _uiState.update { it.copy(statusMessage = "Starting evaluation pipeline...") }
                    }
                    is EvaluationProgress.LoadingModel -> {
                        _uiState.update { it.copy(statusMessage = "Loading model ${progress.modelId}...") }
                    }
                    is EvaluationProgress.Evaluating -> {
                        _uiState.update {
                            it.copy(
                                tokensGenerated = progress.tokensGenerated,
                                statusMessage = "Evaluating communication (${progress.tokensGenerated} tokens generated)..."
                            )
                        }
                    }
                    is EvaluationProgress.Validating -> {
                        _uiState.update { it.copy(statusMessage = "Verifying rubric adherence and verbatim quotes...") }
                    }
                    is EvaluationProgress.Retrying -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = "Output failed validation; retrying with corrective prompt: ${progress.reason}"
                            )
                        }
                    }
                    is EvaluationProgress.Completed -> {
                        val activePack = coachingPackRepository.getActivePack().first()
                        val exercise = activePack?.exercises?.find { it.id == progress.record.report.exerciseId }
                        _uiState.update {
                            it.copy(
                                assessment = progress.record,
                                recommendedExercise = exercise,
                                isLoading = false,
                                statusMessage = null
                            )
                        }
                    }
                    is EvaluationProgress.Failed -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = progress.error,
                                statusMessage = null
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelEvaluation() {
        evaluationJob?.cancel()
        _uiState.update {
            it.copy(
                isLoading = false,
                statusMessage = null
            )
        }
    }

    fun retryEvaluation() {
        _uiState.update { it.copy(errorMessage = null) }
        startEvaluation()
    }

    fun submitFeedback(quality: EvidenceQuality) {
        val assessmentId = _uiState.value.assessment?.id ?: return
        viewModelScope.launch {
            learningRepository?.updateAssessmentFeedback(assessmentId, quality)
            _uiState.update { it.copy(feedbackQuality = quality) }
        }
    }
}
