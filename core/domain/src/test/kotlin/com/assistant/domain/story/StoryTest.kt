package com.assistant.domain.story

import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.common.FocusArea
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.PackValidationResult
import com.assistant.domain.evaluation.PackValidator
import com.assistant.domain.evaluation.StoryRubric
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.practice.PracticeExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTest {

    @Test
    fun aTitleIsRequiredAndTitleAndNotesHaveLimits() {
        assertEquals(setOf(StoryInputError.TITLE_MISSING), StoryInput.validate("   ", ""))
        assertEquals(emptySet<StoryInputError>(), StoryInput.validate("  The launch night  ", "beats"))
        assertEquals(setOf(StoryInputError.TITLE_TOO_LONG), StoryInput.validate("x".repeat(Story.MAX_TITLE_LENGTH + 1), ""))
        assertEquals(emptySet<StoryInputError>(), StoryInput.validate("x".repeat(Story.MAX_TITLE_LENGTH), ""))
        assertEquals(setOf(StoryInputError.NOTES_TOO_LONG), StoryInput.validate("ok", "n".repeat(Story.MAX_NOTES_LENGTH + 1)))
    }

    @Test
    fun theRubricHasSixPartsAndAllBelongToStorytelling() {
        assertEquals(
            listOf("story_hook", "story_setting", "story_tension", "story_turn", "story_resolution", "story_point"),
            StoryRubric.KEYS
        )
        StoryRubric.RUBRIC.dimensions.forEach { assertEquals(5, it.bandDescriptors.size) }
        assertTrue(FocusArea.STORYTELLING.dimensions.containsAll(StoryRubric.KEYS))
        FocusArea.entries.filter { it != FocusArea.STORYTELLING }.forEach { area ->
            assertTrue(area.dimensions.none { it in StoryRubric.KEYS })
        }
    }

    @Test
    fun theStorytellingPackUsesTheStoryRubricAndTheStoryDrillsAndIsValid() {
        val pack = BuiltInPacks.STORYTELLING_PACK
        assertEquals("2.0.0", pack.version)
        assertEquals(StoryRubric.RUBRIC, pack.rubrics.single())
        assertEquals(
            PracticeExercise.STORY_DRILLS.map { listOf(it.id, it.title, it.prompt, it.targetDurationSec, it.targetSkills) },
            pack.exercises.map { listOf(it.id, it.title, it.prompt, it.durationSec, it.targetSkills) }
        )
        assertTrue(PackValidator.validate(pack) is PackValidationResult.Valid)
    }

    @Test
    fun storyDrillsTargetOnlyStoryKeysAndAreStorytellingDrills() {
        PracticeExercise.STORY_DRILLS.forEach { drill ->
            assertTrue(drill.id, StoryRubric.KEYS.containsAll(drill.targetSkills))
            val activity = PracticeActivityCatalog.byId("drill:${drill.id}")!!
            assertEquals(ActivityType.DRILL, activity.type)
            assertEquals(FocusArea.STORYTELLING, activity.area)
        }
    }

    @Test
    fun storyExercisesUseTheStoryRubricAndOthersDoNot() {
        assertTrue(StoryExercises.usesStoryRubric("star_story"))
        assertTrue(StoryExercises.usesStoryRubric("baseline_story"))
        PracticeExercise.STORY_DRILLS.forEach { assertTrue(StoryExercises.usesStoryRubric(it.id)) }
        StoryType.entries.forEach { assertTrue(StoryExercises.usesStoryRubric(it.tellingExercise.id)) }

        assertFalse(StoryExercises.usesStoryRubric("explain_60s"))
        assertFalse(StoryExercises.usesStoryRubric("baseline_intro"))
        assertFalse(StoryExercises.usesStoryRubric(null))
    }

    @Test
    fun tellingsAreHiddenFromTheDrillListAndResolvedById() {
        val tellingIds = StoryExercises.TELLINGS.map { it.id }
        assertEquals(StoryType.entries.size, tellingIds.toSet().size)
        assertTrue(PracticeExercise.BUILT_IN_EXERCISES.none { it.id in tellingIds })
        assertTrue(PracticeActivityCatalog.ALL.none { it.exerciseId in tellingIds })
        assertTrue(BaselineTasks.ALL.none { it.id in tellingIds })
        assertEquals("story_tell_lesson", StoryExercises.tellingById("story_tell_lesson")?.id)
        assertNull(StoryExercises.tellingById("star_story"))
    }

    @Test
    fun aStoryOffersItsTypesTellingFirstThenTheDrills() {
        val story = Story("s", "Launch night", StoryType.PROBLEM_SOLVED, createdAt = 1, updatedAt = 1)
        val offered = StoryExercises.forStory(story)
        assertEquals("story_tell_problem", offered.first().id)
        assertEquals(PracticeExercise.STORY_DRILLS, offered.drop(1))
    }
}
