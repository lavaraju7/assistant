package com.assistant.domain.common

/**
 * The steps between stopping a recording and reading its feedback (PLAN.md U2b, UX redesign 3.5).
 * Speech analysis runs the first six, AI feedback the next four; each is shown as its own list. A
 * model being set up (PLAN.md U1c) runs the last two.
 */
enum class ProcessingStage {
    READING_AUDIO,
    FINDING_SPEECH,
    TRANSCRIBING,
    TIMING_WORDS,
    MEASURING,
    SAVING_REPORT,
    LOADING_MODEL,
    WRITING_FEEDBACK,
    CHECKING_FEEDBACK,
    SAVING_FEEDBACK,
    DOWNLOADING_MODEL,
    CHECKING_MODEL
}

enum class StageStatus {
    WAITING,
    RUNNING,
    DONE,

    /** Not needed this time, for example word timing without the speech-timing model. */
    SKIPPED,
    FAILED
}

data class StageState(val stage: ProcessingStage, val status: StageStatus)

/**
 * Where a run of [ProcessingStage]s stands. Immutable: each event returns a new value.
 *
 * Rules:
 * - Starting a stage finishes every earlier stage: one that was running is done, one that never
 *   started was skipped. Later stages go back to waiting.
 * - Starting an earlier stage again (the AI's output failed its checks and is written again)
 *   counts a new [attempt].
 * - [fail] marks the running stage failed, so the user is told which step went wrong; with none
 *   running, the first waiting one.
 * - [complete] finishes the running stage; stages that never started were skipped.
 * - A stage outside the plan is ignored.
 */
data class ProcessingProgress(
    val stages: List<StageState>,
    /** 1, or 2 and more once a stage ran again. */
    val attempt: Int = 1
) {

    val current: ProcessingStage? get() = stages.firstOrNull { it.status == StageStatus.RUNNING }?.stage

    val failedStage: ProcessingStage? get() = stages.firstOrNull { it.status == StageStatus.FAILED }?.stage

    val isFinished: Boolean
        get() = stages.all { it.status == StageStatus.DONE || it.status == StageStatus.SKIPPED }

    fun statusOf(stage: ProcessingStage): StageStatus? = stages.firstOrNull { it.stage == stage }?.status

    fun start(stage: ProcessingStage): ProcessingProgress {
        val index = stages.indexOfFirst { it.stage == stage }
        if (index < 0 || stages[index].status == StageStatus.RUNNING) return this
        val furthest = stages.indexOfLast { it.status != StageStatus.WAITING }
        val again = index < furthest
        return copy(
            stages = stages.mapIndexed { i, state ->
                when {
                    i < index -> state.copy(status = finished(state.status))
                    i == index -> state.copy(status = StageStatus.RUNNING)
                    else -> state.copy(status = StageStatus.WAITING)
                }
            },
            attempt = if (again) attempt + 1 else attempt
        )
    }

    fun fail(): ProcessingProgress {
        val index = stages.indexOfFirst { it.status == StageStatus.RUNNING }
            .takeIf { it >= 0 } ?: stages.indexOfFirst { it.status == StageStatus.WAITING }
        if (index < 0) return this
        return copy(stages = stages.mapIndexed { i, state -> if (i == index) state.copy(status = StageStatus.FAILED) else state })
    }

    fun complete(): ProcessingProgress =
        copy(stages = stages.map { it.copy(status = finished(it.status)) })

    private fun finished(status: StageStatus): StageStatus = when (status) {
        StageStatus.RUNNING -> StageStatus.DONE
        StageStatus.WAITING -> StageStatus.SKIPPED
        else -> status
    }

    companion object {
        val SPEECH_ANALYSIS = listOf(
            ProcessingStage.READING_AUDIO,
            ProcessingStage.FINDING_SPEECH,
            ProcessingStage.TRANSCRIBING,
            ProcessingStage.TIMING_WORDS,
            ProcessingStage.MEASURING,
            ProcessingStage.SAVING_REPORT
        )

        val AI_FEEDBACK = listOf(
            ProcessingStage.LOADING_MODEL,
            ProcessingStage.WRITING_FEEDBACK,
            ProcessingStage.CHECKING_FEEDBACK,
            ProcessingStage.SAVING_FEEDBACK
        )

        /** Downloading a model, then checking its checksum and that it loads (PLAN.md U1c). */
        val MODEL_SETUP = listOf(
            ProcessingStage.DOWNLOADING_MODEL,
            ProcessingStage.CHECKING_MODEL
        )

        /** Every stage of [plan] waiting. */
        fun of(plan: List<ProcessingStage>) = ProcessingProgress(plan.map { StageState(it, StageStatus.WAITING) })
    }
}
