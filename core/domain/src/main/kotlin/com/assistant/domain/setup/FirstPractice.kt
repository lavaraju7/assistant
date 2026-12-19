package com.assistant.domain.setup

import com.assistant.domain.evaluation.PackExercise

/** Where the user goes when first-time setup is finished (PLAN.md U1e). */
enum class AfterSetup {
    /** Home, with nothing started. */
    HOME,

    /** The starting check, which measures where the user begins. */
    BASELINE,

    /** One short exercise, for a user who would rather just start speaking. */
    FIRST_EXERCISE
}

object FirstPractice {

    /**
     * The shortest exercise of [exercises], the first listed among equals, so a first try is quick.
     * Null when the list is empty. Taken from the pack's own data, not a fixed id (Hard Rule 10).
     */
    fun shortestExercise(exercises: List<PackExercise>): PackExercise? =
        exercises.filter { it.durationSec > 0 }.minByOrNull { it.durationSec }
}
