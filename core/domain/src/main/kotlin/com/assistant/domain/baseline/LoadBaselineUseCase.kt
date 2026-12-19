package com.assistant.domain.baseline

import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.RecordingRepository

/** What is stored for one task of the round on show. Nulls mean nothing yet. */
data class BaselineTaskStatus(
    val task: BaselineTask,
    /** The recording of the task's attempt, null when the task has not been done. */
    val recordingId: String?,
    /** Whether the recording's measurements were stored. */
    val analysed: Boolean,
    /** Whether the AI review of the recording was run and stored. */
    val evaluated: Boolean
) {
    val done: Boolean get() = recordingId != null
}

/**
 * Where the baseline stands. [tasks] describes the round under way, or the latest finished round
 * when none is under way. [report] is for the latest finished round (null until one is finished).
 */
data class BaselineState(
    val progress: BaselineProgress,
    val tasks: List<BaselineTaskStatus>,
    val report: BaselineReport.Ready?,
    /** Provisional measurements of the round under way; null when none is under way or nothing is measured yet. */
    val early: EarlyMeasures? = null
)

/**
 * Reads the stored attempts, recordings and assessments and builds [BaselineState]. Reads only:
 * it never runs an evaluation, so opening the baseline cannot start a long model run.
 */
class LoadBaselineUseCase(
    private val recordingRepository: RecordingRepository,
    private val evaluationRepository: EvaluationRepository
) {
    suspend fun load(attempts: List<ExerciseAttempt>): BaselineState {
        val progress = BaselineProgress.from(attempts)
        val latest = progress.latestRound
        val shown: Map<String, ExerciseAttempt> = when {
            progress.isInProgress -> progress.current
            latest != null -> latest.attemptByTask
            else -> emptyMap()
        }
        val statuses = BaselineTasks.ALL.map { task -> task to statusOf(task, shown[task.id]) }
        val report = latest?.let { round ->
            // The report is always for the latest finished round, even while a repeat is under way.
            val results = BaselineTasks.ALL.map { task ->
                val recordingId = recordingIdOf(round.attemptByTask[task.id])
                BaselineTaskResult(
                    task = task,
                    speech = recordingId?.let { recordingRepository.getSpeechReport(it) },
                    assessment = recordingId?.let { evaluationRepository.getAssessmentsForRecording(it).firstOrNull() }
                )
            }
            BaselineReportBuilder.build(round, results) as? BaselineReport.Ready
        }
        val early = if (!progress.isInProgress) null else BaselineReportBuilder.early(
            progress.current.mapNotNull { (taskId, attempt) ->
                val task = BaselineTasks.byId(taskId) ?: return@mapNotNull null
                val recordingId = recordingIdOf(attempt)
                BaselineTaskResult(task, recordingId?.let { recordingRepository.getSpeechReport(it) }, assessment = null)
            }
        )
        return BaselineState(progress, statuses.map { it.second }, report, early)
    }

    private suspend fun statusOf(task: BaselineTask, attempt: ExerciseAttempt?): BaselineTaskStatus {
        val recordingId = recordingIdOf(attempt)
        return BaselineTaskStatus(
            task = task,
            recordingId = recordingId,
            analysed = recordingId != null && recordingRepository.getSpeechReport(recordingId) != null,
            evaluated = recordingId != null && evaluationRepository.getAssessmentsForRecording(recordingId).isNotEmpty()
        )
    }

    private fun recordingIdOf(attempt: ExerciseAttempt?): String? = attempt?.sessionId?.let(PracticeSessions::recordingIdFor)
}
