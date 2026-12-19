package com.assistant.domain.baseline

import com.assistant.domain.learning.ExerciseAttempt

/** A finished pass through all five tasks: the latest attempt of each, and when the last one was done. */
data class BaselineRound(val attempts: List<ExerciseAttempt>, val completedAt: Long) {
    val attemptByTask: Map<String, ExerciseAttempt> get() = attempts.associateBy { it.exerciseId }
}

/**
 * Where the user is in the baseline, worked out only from the stored exercise attempts, so there
 * is no extra state to lose or fall out of step.
 *
 * Attempts are walked in time order. A task done again before the round is complete replaces the
 * earlier attempt. When all five tasks have an attempt the round is complete and the next attempt
 * starts a new one (the repeat, [REPEAT_AFTER_DAYS] later).
 */
class BaselineProgress private constructor(
    val rounds: List<BaselineRound>,
    /** Attempts of the round now under way, by task id; empty when none is started. */
    val current: Map<String, ExerciseAttempt>
) {
    val latestRound: BaselineRound? get() = rounds.lastOrNull()
    val hasCompletedRound: Boolean get() = rounds.isNotEmpty()
    val isInProgress: Boolean get() = current.isNotEmpty()

    /** Tasks still to do in the round under way (all five when none is started). */
    val remainingTasks: List<BaselineTask> get() = BaselineTasks.ALL.filter { it.id !in current }
    val doneCount: Int get() = current.size
    val nextTask: BaselineTask? get() = remainingTasks.firstOrNull()

    /**
     * Rough minutes still needed to record [remainingTasks]: each task's length plus
     * [TASK_OVERHEAD_SEC] to read the prompt and wait for the measurements. AI reviews are
     * optional and not counted. Rounded up, so it never promises less than it takes.
     */
    val minutesLeft: Int
        get() = (remainingTasks.sumOf { it.targetDurationSec + TASK_OVERHEAD_SEC } + 59) / 60

    /** True once [REPEAT_AFTER_DAYS] have passed since the latest finished round, and no repeat is under way. */
    fun isRepeatDue(nowMs: Long): Boolean =
        !isInProgress && latestRound?.let { nowMs - it.completedAt >= REPEAT_AFTER_DAYS * DAY_MS } == true

    companion object {
        const val REPEAT_AFTER_DAYS = 28
        const val TASK_OVERHEAD_SEC = 90
        private const val DAY_MS = 24L * 60 * 60 * 1000

        fun from(attempts: List<ExerciseAttempt>): BaselineProgress {
            val rounds = mutableListOf<BaselineRound>()
            var current = linkedMapOf<String, ExerciseAttempt>()
            attempts.filter { BaselineTasks.byId(it.exerciseId) != null }
                .sortedWith(compareBy({ it.completedAt }, { it.id }))
                .forEach { attempt ->
                    current[attempt.exerciseId] = attempt
                    if (current.size == BaselineTasks.ALL.size) {
                        rounds += BaselineRound(
                            attempts = BaselineTasks.ALL.map { current.getValue(it.id) },
                            completedAt = attempt.completedAt
                        )
                        current = linkedMapOf()
                    }
                }
            return BaselineProgress(rounds, current)
        }
    }
}
