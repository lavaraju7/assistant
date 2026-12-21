package com.assistant.feature.evaluation

import com.assistant.R
import com.assistant.ui.UiText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.attempt.AttemptComparison
import com.assistant.domain.attempt.LoadAttemptComparisonUseCase
import com.assistant.domain.common.ProcessingProgress
import com.assistant.domain.common.ProcessingStage
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.DeliveryDimensions
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.PackExercise
import com.assistant.domain.evaluation.RubricChoice
import com.assistant.domain.story.StoryExercises
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.evaluation.SpeechFactsContext
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.profile.UserProfileRepository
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
    /** The AI feedback steps (PLAN.md U2b): kept after a failure so the screen can say which step failed. */
    val stages: ProcessingProgress? = null,
    val tokensGenerated: Int = 0,
    val errorMessage: UiText? = null,
    /** The AI's output failed checks twice: the screen shows a plain message, not [errorMessage]. */
    val errorIsInvalidOutput: Boolean = false,
    val userAnswer: String = "",
    val recordingId: String? = null,
    val turnId: String? = null,
    val activePackName: String = "",
    val recommendedExercise: PackExercise? = null,
    /** The exercise this recording was made for, so the user can try it again (PLAN.md U3b); null for chat. */
    val practiseAgainExerciseId: String? = null,
    /** What was measured from the recording (pace, pauses, fillers); null for a chat answer. Kept apart from the AI ratings. */
    val measured: SpeechFactsContext? = null,
    /** This attempt beside the last one at the same exercise (PLAN.md U3e); null until loaded or for chat. */
    val comparison: AttemptComparison? = null,
    val feedbackQuality: EvidenceQuality = EvidenceQuality.UNRATED,
    /** The recording's full measured report, for the Measured column (DESIGN-SPEC.md 6.4); null for chat. */
    val speechReport: SpeechReport? = null,
    /** The user's own pace and filler targets (decision 119): only against these is a change called better or worse. */
    val targets: SpeakingTargets = SpeakingTargets.DEFAULT,
    /** When the recording was made and how long it is, for the header; null for chat. */
    val recordedAtMs: Long? = null,
    val durationMs: Long? = null
)

@HiltViewModel
class EvaluationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val evaluateCommunicationUseCase: EvaluateCommunicationUseCase,
    private val evaluationRepository: EvaluationRepository,
    private val coachingPackRepository: CoachingPackRepository,
    private val recordingRepository: RecordingRepository,
    private val learningRepository: LearningRepository? = null,
    private val sessionRepository: SessionRepository? = null,
    private val loadAttemptComparison: LoadAttemptComparisonUseCase? = null,
    private val profileRepository: UserProfileRepository? = null
) : ViewModel() {

    val recordingId: String? = savedStateHandle["recordingId"]
    val turnId: String? = savedStateHandle["turnId"]

    private val _uiState = MutableStateFlow(
        EvaluationUiState(
            recordingId = recordingId,
            turnId = turnId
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
            val id = recordingId?.takeIf { it.isNotBlank() }
            val report = id?.let { recordingRepository.getSpeechReport(it) }
            val recording = id?.let { recordingRepository.getRecording(it) }
            val targets = profileRepository?.getProfile()?.preferencesJson
                ?.let(ProfilePreferences::speakingTargets) ?: SpeakingTargets.DEFAULT
            _uiState.update {
                it.copy(
                    activePackName = packName,
                    measured = report?.let(SpeechFactsContext::from),
                    speechReport = report,
                    targets = targets,
                    recordedAtMs = recording?.createdAt,
                    durationMs = recording?.durationMs
                )
            }

            // 1. Load the answer from storage: the route carries ids only, never the text (S9).
            // It is also the transcript shown with the feedback (PLAN.md U3d).
            val answer = when {
                !turnId.isNullOrBlank() -> sessionRepository?.getTurn(turnId)?.text.orEmpty()
                !recordingId.isNullOrBlank() ->
                    recordingRepository.getTranscriptWords(recordingId).joinToString(" ") { it.word }
                else -> ""
            }
            _uiState.update { it.copy(userAnswer = answer) }

            // 2. Check if assessment is already persisted
            val existing = when {
                !recordingId.isNullOrBlank() -> evaluationRepository.getAssessmentsForRecording(recordingId).firstOrNull()
                !turnId.isNullOrBlank() -> evaluationRepository.getAssessmentsForTurn(turnId).firstOrNull()
                else -> null
            }

            if (existing != null) {
                val exercise = recommendedExerciseFor(existing)
                val practiseAgainId = practiseAgainExerciseId()
                val comparison = comparisonForThisRecording()
                _uiState.update {
                    it.copy(
                        assessment = DeliveryDimensions.forDisplay(existing),
                        recommendedExercise = exercise,
                        practiseAgainExerciseId = practiseAgainId,
                        comparison = comparison,
                        isLoading = false
                    )
                }
                return@launch
            }

            // 3. Auto-start evaluation if answer is present; otherwise say why there is none.
            // Reachable from Recordings and History (PLAN.md U2c), so a recording analysed
            // without a speech model can be opened here.
            startEvaluation()
        }
    }

    fun startEvaluation() {
        val answer = _uiState.value.userAnswer
        if (answer.isBlank()) {
            _uiState.update { it.copy(errorMessage = UiText.of(R.string.evaluation_error_no_answer)) }
            return
        }

        evaluationJob?.cancel()
        evaluationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    errorIsInvalidOutput = false,
                    stages = ProcessingProgress.of(ProcessingProgress.AI_FEEDBACK),
                    tokensGenerated = 0
                )
            }

            var speechFacts: SpeechFactsContext? = null
            var asrLowConfidence = false

            val currentRecId = _uiState.value.recordingId
            if (!currentRecId.isNullOrBlank()) {
                val speechReport = recordingRepository.getSpeechReport(currentRecId)
                if (speechReport != null) {
                    speechFacts = SpeechFactsContext.from(speechReport)
                    asrLowConfidence = speechReport.pace.confidence == MetricConfidence.LOW
                }
            }

            val sessionId = resolveSessionId(_uiState.value.turnId, currentRecId)
            val request = EvaluationRequest(
                userAnswer = answer,
                turnId = _uiState.value.turnId,
                recordingId = currentRecId,
                sessionId = sessionId,
                speechFacts = speechFacts,
                asrConfidenceLow = asrLowConfidence,
                rubricChoice = rubricChoiceFor(currentRecId)
            )

            evaluateCommunicationUseCase.execute(request).collect { progress ->
                when (progress) {
                    is EvaluationProgress.Starting -> Unit
                    is EvaluationProgress.LoadingModel -> advance(ProcessingStage.LOADING_MODEL)
                    is EvaluationProgress.Evaluating -> {
                        advance(ProcessingStage.WRITING_FEEDBACK)
                        _uiState.update { it.copy(tokensGenerated = progress.tokensGenerated) }
                    }
                    is EvaluationProgress.Validating -> advance(ProcessingStage.CHECKING_FEEDBACK)
                    // The output failed its checks: it is written again, a second attempt.
                    is EvaluationProgress.Retrying -> {
                        advance(ProcessingStage.WRITING_FEEDBACK)
                        _uiState.update { it.copy(tokensGenerated = 0) }
                    }
                    is EvaluationProgress.Saving -> advance(ProcessingStage.SAVING_FEEDBACK)
                    is EvaluationProgress.Completed -> {
                        val exercise = recommendedExerciseFor(progress.record)
                        val practiseAgainId = practiseAgainExerciseId()
                        val comparison = comparisonForThisRecording()
                        _uiState.update {
                            it.copy(
                                assessment = DeliveryDimensions.forDisplay(progress.record),
                                recommendedExercise = exercise,
                                practiseAgainExerciseId = practiseAgainId,
                                comparison = comparison,
                                isLoading = false,
                                stages = it.stages?.complete()
                            )
                        }
                    }
                    is EvaluationProgress.Failed -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = progress.error?.let(UiText::Plain),
                                errorIsInvalidOutput = progress.invalidOutput,
                                stages = it.stages?.fail()
                            )
                        }
                    }
                }
            }
        }
    }

    private fun advance(stage: ProcessingStage) {
        _uiState.update { it.copy(stages = it.stages?.start(stage)) }
    }

    fun cancelEvaluation() {
        evaluationJob?.cancel()
        _uiState.update {
            it.copy(
                isLoading = false,
                stages = null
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
     * A recording of a story exercise is scored on the story rubric (PLAN.md P3.2 ST2). The exercise
     * is the practice session's mode; a recording without a practice session keeps the active pack.
     */
    private suspend fun rubricChoiceFor(recordingId: String?): RubricChoice {
        if (recordingId.isNullOrBlank()) return RubricChoice.ACTIVE_PACK
        val exerciseId = sessionRepository?.getSession(PracticeSessions.sessionIdFor(recordingId))?.mode
        return if (StoryExercises.usesStoryRubric(exerciseId)) RubricChoice.STORY else RubricChoice.ACTIVE_PACK
    }

    /** This recording beside the last attempt at the same exercise; null for a chat answer. */
    private suspend fun comparisonForThisRecording(): AttemptComparison? {
        val id = recordingId?.takeIf { it.isNotBlank() } ?: return null
        return loadAttemptComparison?.load(id)
    }

    /**
     * The exercise a practice recording was made for, or null for a chat answer or a recording
     * with no practice session. A baseline task, story telling or read-aloud check opens in Practice too.
     */
    private suspend fun practiseAgainExerciseId(): String? {
        val id = recordingId?.takeIf { it.isNotBlank() } ?: return null
        return sessionRepository?.getSession(PracticeSessions.sessionIdFor(id))?.mode?.takeIf { it.isNotBlank() }
    }

    /** The recommended exercise from the pack that scored [record], which for a story is not the active pack. */
    private suspend fun recommendedExerciseFor(record: AssessmentRecord): PackExercise? {
        val pack = coachingPackRepository.getPack(record.packId, record.packVersion)
            ?: coachingPackRepository.getActivePack().first()
        return pack?.exercises?.find { it.id == record.report.exerciseId }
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
