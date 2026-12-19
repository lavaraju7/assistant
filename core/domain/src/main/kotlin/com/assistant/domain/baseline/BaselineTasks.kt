package com.assistant.domain.baseline

import com.assistant.domain.practice.PracticeExercise

/** One of the five spoken tasks of the baseline (PLAN.md Phase 3, P3.1, D7). */
data class BaselineTask(
    val id: String,
    val title: String,
    val description: String,
    val prompt: String,
    val targetDurationSec: Int,
    val targetSkills: List<String>
) {
    /** The same task as a practice exercise, so it runs through the ordinary recording and analysis. */
    fun asExercise(): PracticeExercise = PracticeExercise(
        id = id,
        title = title,
        description = description,
        targetDurationSec = targetDurationSec,
        prompt = prompt,
        targetSkills = targetSkills
    )
}

/**
 * The fixed baseline. Five different kinds of speaking, so one weak kind cannot decide the result.
 * About 15 minutes in all, including the wait for analysis. Ids start with [ID_PREFIX] and are not
 * in the drill catalog, so they are never recommended as practice.
 */
object BaselineTasks {
    const val ID_PREFIX = "baseline_"

    val ALL: List<BaselineTask> = listOf(
        BaselineTask(
            id = "baseline_intro",
            title = "Introduce yourself",
            description = "Speak as you would to someone you have just met at work.",
            prompt = "Tell us who you are, what you do, and one thing you enjoy outside work.",
            targetDurationSec = 60,
            targetSkills = listOf("clarity", "conciseness")
        ),
        BaselineTask(
            id = "baseline_explain",
            title = "Explain something you know well",
            description = "Choose anything you know well, from a hobby to a tool you use.",
            prompt = "Explain it to someone who knows nothing about it. Say what it is, why it matters, and how it works.",
            targetDurationSec = 90,
            targetSkills = listOf("explanation_quality", "logical_structure")
        ),
        BaselineTask(
            id = "baseline_story",
            title = "Tell a story",
            description = "A real moment from your life: it can be small.",
            prompt = "Tell us about a time something went differently than you expected. Say what happened and what you took from it.",
            targetDurationSec = 90,
            targetSkills = listOf("storytelling", "transitions")
        ),
        BaselineTask(
            id = "baseline_process",
            title = "Describe how to do something",
            description = "Pick a task with steps, such as cooking a dish or setting something up.",
            prompt = "Walk someone through it step by step, so they could do it after hearing you once.",
            targetDurationSec = 90,
            targetSkills = listOf("logical_structure", "sentence_construction")
        ),
        BaselineTask(
            id = "baseline_opinion",
            title = "Give an opinion",
            description = "Take a side. There is no right answer.",
            prompt = "Should people work from home more often? Give your view and at least two reasons.",
            targetDurationSec = 90,
            targetSkills = listOf("clarity", "vocabulary", "grammar")
        )
    )

    val EXERCISES: List<PracticeExercise> = ALL.map { it.asExercise() }

    fun byId(id: String?): BaselineTask? = ALL.firstOrNull { it.id == id }

    fun isBaselineId(id: String?): Boolean = id != null && id.startsWith(ID_PREFIX)
}
