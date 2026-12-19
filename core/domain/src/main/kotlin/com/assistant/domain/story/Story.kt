package com.assistant.domain.story

import com.assistant.domain.evaluation.StoryRubric
import com.assistant.domain.practice.PracticeExercise

/**
 * The kinds of story the story bank knows (SPEC.md CC6, PLAN.md P3.2 ST4). Each has one telling
 * exercise, run through ordinary Practice so every telling gets the normal measurements.
 */
enum class StoryType(val tellingExercise: PracticeExercise) {
    MOMENT(
        PracticeExercise(
            id = "story_tell_moment",
            title = "Tell a moment",
            description = "One short scene from your life, told so the listener can see it.",
            targetDurationSec = 90,
            prompt = "Tell this story as one moment: where you were, what happened, and why it stayed with you.",
            targetSkills = StoryRubric.KEYS
        )
    ),
    PROBLEM_SOLVED(
        PracticeExercise(
            id = "story_tell_problem",
            title = "Tell a problem you solved",
            description = "A problem, what you tried, and how it ended.",
            targetDurationSec = 120,
            prompt = "Tell this story: what the problem was, what made it hard, what you did, and how it ended.",
            targetSkills = StoryRubric.KEYS
        )
    ),
    LESSON(
        PracticeExercise(
            id = "story_tell_lesson",
            title = "Tell a lesson you learned",
            description = "Something that happened and what it taught you.",
            targetDurationSec = 120,
            prompt = "Tell this story and end with the one thing it taught you, in a single sentence.",
            targetSkills = StoryRubric.KEYS
        )
    ),
    EXAMPLE(
        PracticeExercise(
            id = "story_tell_example",
            title = "Explain with an example",
            description = "Use a real example to make an idea clear.",
            targetDurationSec = 90,
            prompt = "Say the idea in one sentence, then tell this story as the example that shows it.",
            targetSkills = StoryRubric.KEYS
        )
    ),
    PITCH(
        PracticeExercise(
            id = "story_tell_pitch",
            title = "Tell a short pitch",
            description = "A short story that makes someone want something: an idea, a plan, a product.",
            targetDurationSec = 60,
            prompt = "Tell this story as a short pitch: the problem someone has, the change, and what you ask for.",
            targetSkills = StoryRubric.KEYS
        )
    )
}

/**
 * One of the user's own stories in the story bank (SPEC.md CC6). Tellings are recordings linked
 * through [com.assistant.domain.learning.ExerciseAttempt.storyId].
 *
 * [notes] are the user's preparation and are never put into a prompt (PLAN.md ST3): the model
 * judges only what was said.
 */
data class Story(
    val id: String,
    val title: String,
    val type: StoryType,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val archived: Boolean = false
) {
    companion object {
        const val MAX_TITLE_LENGTH = 80
        const val MAX_NOTES_LENGTH = 1_000
    }
}

/** Why a story could not be saved. The screen shows each as plain resource text. */
enum class StoryInputError { TITLE_MISSING, TITLE_TOO_LONG, NOTES_TOO_LONG }

object StoryInput {
    /** The problems with a title and notes the user typed, empty when they can be saved. */
    fun validate(title: String, notes: String): Set<StoryInputError> = buildSet {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) add(StoryInputError.TITLE_MISSING)
        if (trimmed.length > Story.MAX_TITLE_LENGTH) add(StoryInputError.TITLE_TOO_LONG)
        if (notes.trim().length > Story.MAX_NOTES_LENGTH) add(StoryInputError.NOTES_TOO_LONG)
    }
}
