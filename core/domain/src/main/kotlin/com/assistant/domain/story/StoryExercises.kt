package com.assistant.domain.story

import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.practice.PracticeExercise

/**
 * Which practice exercises are stories (PLAN.md P3.2 ST2). Recordings of these are scored on the
 * story-structure rubric whatever pack is active; every other recording keeps the active pack's.
 */
object StoryExercises {

    /** The hidden telling exercises, one per [StoryType]. Not in the drill list or the ranker. */
    val TELLINGS: List<PracticeExercise> = StoryType.entries.map { it.tellingExercise }

    private val storyIds: Set<String> = buildSet {
        add("star_story")
        add("baseline_story")
        addAll(PracticeExercise.STORY_DRILLS.map { it.id })
        addAll(TELLINGS.map { it.id })
    }

    init {
        // A renamed baseline or drill id would silently drop it from the story rubric.
        check(BaselineTasks.byId("baseline_story") != null)
        check(PracticeExercise.BUILT_IN_EXERCISES.any { it.id == "star_story" })
    }

    fun usesStoryRubric(exerciseId: String?): Boolean = exerciseId != null && exerciseId in storyIds

    /** A hidden telling exercise by id, for Practice to open; null for anything else. */
    fun tellingById(id: String?): PracticeExercise? = TELLINGS.firstOrNull { it.id == id }

    /**
     * The exercises the story bank can start for a story: its type's telling, then the story
     * drills. Their order is the order shown.
     */
    fun forStory(story: Story): List<PracticeExercise> = listOf(story.type.tellingExercise) + PracticeExercise.STORY_DRILLS
}
