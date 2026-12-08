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
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.prompt.SpeechFactsContext
import com.assistant.domain.session.SessionRepository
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
    /** What the evaluation is doing now; the screen turns it into resource text. */
    val status: EvaluationStatus? = null,
    val tokensGenerated: Int = 0,
    val errorMessage: String? = null,
    /** The AI's output failed checks twice: the screen shows a plain message, not [errorMessage]. */
    val errorIsInvalidOutput: Boolean = false,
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
    private val learningRepository: LearningRepository? = null,
    private val sessionRepository: SessionRepository? = null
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
                    errorIsInvalidOutput = false,
                    status = EvaluationStatus.STARTING,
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
                sessionId = resolveSessionId(_uiState.value.turnId, currentRecId),
                speechFacts = speechFacts,
                asrConfidenceLow = asrLowConfidence
            )

            evaluateCommunicationUseCase.execute(request).collect { progress ->
                when (progress) {
                    is EvaluationProgress.Starting -> {
                        _uiState.update { it.copy(status = EvaluationStatus.STARTING) }
                    }
                    is EvaluationProgress.LoadingModel -> {
                        _uiState.update { it.copy(status = EvaluationStatus.LOADING_MODEL) }
                    }
                    is EvaluationProgress.Evaluating -> {
                        _uiState.update {
                            it.copy(
                                tokensGenerated = progress.tokensGenerated,
                                status = if (it.status == EvaluationStatus.RETRYING) EvaluationStatus.RETRYING else EvaluationStatus.GENERATING
                            )
                        }
                    }
                    is EvaluationProgress.Validating -> {
                        _uiState.update { it.copy(status = EvaluationStatus.CHECKING) }
                    }
                    is EvaluationProgress.Retrying -> {
                        _uiState.update {
                            it.copy(
                                status = EvaluationStatus.RETRYING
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
                                status = null
                            )
                        }
                    }
                    is EvaluationProgress.Failed -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = progress.error,
                                errorIsInvalidOutput = progress.invalidOutput,
                                status = null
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
                status = null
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

    /**
     * The session the answer belongs to: the chat turn's session, or the practice session saved
     * with the recording. Null when neither exists (for example a recording made before M10),
     * in which case the assessment is stored but does not feed skills.
     */
    private suspend fun resolveSessionId(turnId: String?, recordingId: String?): String? {
        val sessions = sessionRepository ?: return null
        if (!turnId.isNullOrBlank()) {
            sessions.getTurn(turnId)?.let { return it.sessionId }
        }
        if (!recordingId.isNullOrBlank()) {
            val practiceSessionId = PracticeSessions.sessionIdFor(recordingId)
            if (sessions.getSession(practiceSessionId) != null) return practiceSessionId
        }
        return null
    }
}

/**
 * Evaluation stages shown to the user. RETRYING stays set while the second attempt generates,
 * so the user keeps seeing why it takes longer.
 */
enum class EvaluationStatus { STARTING, LOADING_MODEL, GENERATING, CHECKING, RETRYING }
