package com.assistant.feature.interview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.interview.InterviewEngine
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.LearningRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One question's side-by-side content (Call A) and communication (Call B) results (PLAN.md M6 Task 7). */
data class QuestionReport(
    val index: Int,
    val questionText: String,
    val contentAssessment: AssessmentRecord?,
    val communicationAssessment: AssessmentRecord?
)

data class InterviewReportUiState(
    val isLoading: Boolean = true,
    val mode: InterviewMode = InterviewMode.TECHNICAL,
    val topic: String = "",
    val questionReports: List<QuestionReport> = emptyList(),
    /** Summary built purely from stored assessments (PLAN.md M6 Task 7), never a fresh LLM call. */
    val averageContentBand: Double? = null,
    val averageCommunicationBand: Double? = null,
    val feedbackByAssessmentId: Map<String, EvidenceQuality> = emptyMap(),
    val errorMessage: String? = null
)

@HiltViewModel
class InterviewReportViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val interviewEngine: InterviewEngine,
    private val evaluationRepository: EvaluationRepository,
    private val learningRepository: LearningRepository? = null
) : ViewModel() {

    private val sessionId: String = savedStateHandle["sessionId"] ?: ""

    private val _uiState = MutableStateFlow(InterviewReportUiState())
    val uiState: StateFlow<InterviewReportUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    private fun load() {
        if (sessionId.isBlank()) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "No interview session specified") }
            return
        }

        viewModelScope.launch {
            val result = interviewEngine.resume(sessionId)
            if (result is DomainResult.Failure) {
                _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                return@launch
            }

            val snapshot = (result as DomainResult.Success).data
            val reports = snapshot.state.questions.map { question ->
                val assessments = evaluationRepository.getAssessmentsForTurn(question.questionTurnId)
                QuestionReport(
                    index = question.index,
                    questionText = question.originalQuestionText,
                    contentAssessment = assessments.firstOrNull { it.kind == AssessmentKind.CONTENT },
                    communicationAssessment = assessments.firstOrNull { it.kind == AssessmentKind.COMMUNICATION }
                )
            }

            val contentBands = reports.mapNotNull { it.contentAssessment }
                .flatMap { it.report.dimensions.map { d -> d.band } }
            val communicationBands = reports.mapNotNull { it.communicationAssessment }
                .flatMap { it.report.dimensions.map { d -> d.band } }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    mode = snapshot.state.mode,
                    topic = snapshot.state.topic,
                    questionReports = reports,
                    averageContentBand = contentBands.takeIf { b -> b.isNotEmpty() }?.average(),
                    averageCommunicationBand = communicationBands.takeIf { b -> b.isNotEmpty() }?.average()
                )
            }
        }
    }

    fun submitFeedback(assessmentId: String, quality: EvidenceQuality) {
        viewModelScope.launch {
            learningRepository?.updateAssessmentFeedback(assessmentId, quality)
            _uiState.update { current ->
                current.copy(feedbackByAssessmentId = current.feedbackByAssessmentId + (assessmentId to quality))
            }
        }
    }
}
