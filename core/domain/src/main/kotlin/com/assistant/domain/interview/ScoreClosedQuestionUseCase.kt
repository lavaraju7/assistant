package com.assistant.domain.interview

import com.assistant.domain.common.BehaviouralFramework
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluateInterviewContentUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.InterviewContentEvaluationRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * Scores one closed interview question (PRAGMA_FINDINGS S3, ARCHITECTURE.md section 7, decision
 * 12): content (Call A) and communication (Call B) as two independent calls, neither seeing the
 * other's result (P4, F7.9), then the content band the engine may adapt difficulty to (F7.7).
 */
class ScoreClosedQuestionUseCase(
    private val evaluateContent: EvaluateInterviewContentUseCase,
    private val evaluateCommunication: EvaluateCommunicationUseCase
) {

    /** Which calls produced a validated assessment; a failed call stores nothing (Hard Rule 4). */
    enum class Outcome { BOTH_SCORED, CONTENT_FAILED, COMMUNICATION_FAILED, BOTH_FAILED }

    data class Result(val content: AssessmentRecord?, val communication: AssessmentRecord?) {
        val outcome: Outcome
            get() = when {
                content == null && communication == null -> Outcome.BOTH_FAILED
                content == null -> Outcome.CONTENT_FAILED
                communication == null -> Outcome.COMMUNICATION_FAILED
                else -> Outcome.BOTH_SCORED
            }

        /** The band difficulty adaptation may use, or null when there is none to trust. */
        val adaptiveBand: Int? get() = content?.let(::adaptiveBandOf)
    }

    /**
     * @param modelLock held around each call, since both share the one chat model.
     * @param onCommunicationStarted called between the two calls, for a status line.
     */
    suspend fun execute(
        sessionId: String,
        pack: CoachingPack,
        question: InterviewQuestionRecord,
        framework: BehaviouralFramework?,
        topic: String?,
        modelLock: Mutex,
        onCommunicationStarted: () -> Unit = {}
    ): Result? {
        val answer = question.answerTexts.joinToString("\n\n").trim()
        if (answer.isBlank()) return null
        val recordingId = question.answerRecordingIds.lastOrNull()

        val content = modelLock.withLock {
            evaluateContent.execute(
                InterviewContentEvaluationRequest(
                    question = question.originalQuestionText,
                    answer = answer,
                    pack = pack,
                    turnId = question.questionTurnId,
                    recordingId = recordingId,
                    sessionId = sessionId,
                    topic = topic?.trim()?.ifBlank { null }
                )
            ).completedRecord()
        }

        onCommunicationStarted()
        val communication = modelLock.withLock {
            evaluateCommunication.execute(
                EvaluationRequest(
                    userAnswer = answer,
                    turnId = question.questionTurnId,
                    recordingId = recordingId,
                    sessionId = sessionId,
                    questionOrPrompt = question.originalQuestionText,
                    behaviouralFramework = framework
                )
            ).completedRecord()
        }
        return Result(content, communication)
    }

    private suspend fun Flow<EvaluationProgress>.completedRecord(): AssessmentRecord? =
        toList().filterIsInstance<EvaluationProgress.Completed>().firstOrNull()?.record

    companion object {
        /**
         * The mean content band, rounded half up, unless confidence is LOW or there are no
         * dimensions: a single low-confidence answer must not move difficulty (Hard Rule 6 spirit).
         */
        fun adaptiveBandOf(content: AssessmentRecord): Int? {
            if (content.confidence == AssessmentConfidence.LOW) return null
            val bands = content.report.dimensions.map { it.band }
            return if (bands.isEmpty()) null else bands.average().roundToInt()
        }
    }
}
