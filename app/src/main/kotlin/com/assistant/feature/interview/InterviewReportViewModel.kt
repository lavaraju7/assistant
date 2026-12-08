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
import com.assistant.domain.interview.LoopCatalog
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.speech.RecordingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/** One question's side-by-side content (Call A) and communication (Call B) results (PLAN.md M6 Task 7). */
data class QuestionReport(
    val index: Int,
    val questionText: String,
    val contentAssessment: AssessmentRecord?,
    val communicationAssessment: AssessmentRecord?,
    /** The loop stage that asked it (P2.5); null in a single interview. */
    val stageNumber: Int? = null,
    val stageTitle: String? = null,
    /** Measured from the last spoken answer to it, if any (IS7); kept apart from the AI opinions. */
    val speech: SpokenAnswerFacts? = null
)

/** A few measured facts from a spoken answer's speech report. */
data class SpokenAnswerFacts(val recordingId: String, val wordsPerMinute: Int, val fillers: Int, val longPauses: Int)

data class InterviewReportUiState(
    val isLoading: Boolean = true,
    val mode: InterviewMode = InterviewMode.TECHNICAL,
    val topic: String = "",
    /** The loop's title when this interview was a loop (P2.5). */
    val loopTitle: String? = null,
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
    private val learningRepository: LearningRepository? = null,
    private val recordingRepository: RecordingRepository? = null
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
            val state = snapshot.state
            val reports = state.questions.map { question ->
                val assessments = evaluationRepository.getAssessmentsForTurn(question.questionTurnId)
                val stage = state.stages.getOrNull(question.stageIndex)
                QuestionReport(
                    index = question.index,
                    questionText = question.originalQuestionText,
                    contentAssessment = assessments.firstOrNull { it.kind == AssessmentKind.CONTENT },
                    communicationAssessment = assessments.firstOrNull { it.kind == AssessmentKind.COMMUNICATION },
                    stageNumber = stage?.let { question.stageIndex + 1 },
                    stageTitle = stage?.title,
                    speech = question.answerRecordingIds.lastOrNull()?.let { speechFacts(it) }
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
                    topic = state.stages.firstOrNull()?.topic ?: state.topic,
                    loopTitle = state.loopId?.let { id -> LoopCatalog.byId(id)?.title },
                    questionReports = reports,
                    averageContentBand = contentBands.takeIf { b -> b.isNotEmpty() }?.average(),
                    averageCommunicationBand = communicationBands.takeIf { b -> b.isNotEmpty() }?.average()
                )
            }
        }
    }

    private suspend fun speechFacts(recordingId: String): SpokenAnswerFacts? {
        val report = recordingRepository?.getSpeechReport(recordingId) ?: return null
        return SpokenAnswerFacts(
            recordingId = recordingId,
            wordsPerMinute = report.pace.value.overallWpm.roundToInt(),
            fillers = report.fluency.value.fillersCount,
            longPauses = report.pauses.value.extendedSilenceCount
        )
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
