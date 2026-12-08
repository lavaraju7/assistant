package com.assistant.domain.practice

import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningTrack
import com.assistant.domain.model.ModelRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeActivityCatalogTest {

    /**
     * Skill ids that can exist: every rubric dimension in the built-in packs, plus the speech
     * metric keys the Progress dashboard reads (ProgressViewModel).
     */
    private val knownSkillIds: Set<String> =
        BuiltInPacks.ALL_BUILT_IN_PACKS.flatMap { pack -> pack.rubrics.flatMap { r -> r.dimensions.map { it.key } } }
            .toSet() + setOf("pace_wpm", "pause_rate", "filler_rate")

    private val catalog = PracticeActivityCatalog.ALL

    @Test
    fun everyActivityHasATrackSkillsObjectivesAndADuration() {
        for (activity in catalog) {
            assertTrue("${activity.id} has no skills", activity.targetSkills.isNotEmpty())
            assertTrue("${activity.id} has no objectives", activity.objectives.isNotEmpty())
            assertTrue("${activity.id} has no duration", activity.estimatedMinutes > 0)
        }
    }

    @Test
    fun everyTargetSkillIsARealSkillId() {
        for (activity in catalog) {
            val unknown = activity.targetSkills.filterNot { it in knownSkillIds }
            assertTrue("${activity.id} targets unknown skills $unknown", unknown.isEmpty())
        }
    }

    @Test
    fun everyObjectiveBelongsToTheActivitysTrack() {
        for (activity in catalog) {
            assertTrue(activity.id, activity.objectives.all { it.track == activity.track })
        }
    }

    @Test
    fun everyObjectiveHasAtLeastOneActivity() {
        val served = catalog.flatMap { it.objectives }.toSet()
        assertEquals(LearningObjective.entries.toSet(), served)
    }

    @Test
    fun idsAreUniqueAndLookUpWorks() {
        assertEquals(catalog.size, catalog.map { it.id }.toSet().size)
        assertEquals("explain_60s", PracticeActivityCatalog.byId("drill:explain_60s")?.exerciseId)
    }

    @Test
    fun everyBuiltInDrillAndEveryInterviewModeIsInTheCatalog() {
        val drillIds = catalog.mapNotNull { it.exerciseId }.toSet()
        assertEquals(PracticeExercise.BUILT_IN_EXERCISES.map { it.id }.toSet(), drillIds)
        assertEquals(InterviewMode.entries.toSet(), catalog.mapNotNull { it.interviewMode }.toSet())
        assertEquals(1, catalog.count { it.type == ActivityType.CONVERSATION })
    }

    @Test
    fun bothTracksHaveActivitiesThatNeedNoModel() {
        // So a missing chat model still leaves something to recommend in each track (SPEC.md H4).
        for (track in LearningTrack.entries) {
            assertTrue(track.name, catalog.any { it.track == track && it.isAvailableWith(emptySet()) })
        }
    }

    @Test
    fun chatActivitiesNeedAChatModelAndAcceptTheFallback() {
        val interview = PracticeActivityCatalog.byId("interview:technical")!!
        assertFalse(interview.isAvailableWith(setOf(ModelRole.ASR)))
        assertEquals(setOf(ModelRole.CHAT), interview.missingRoles(setOf(ModelRole.ASR)))
        assertTrue(interview.isAvailableWith(setOf(ModelRole.CHAT)))
        assertTrue(interview.isAvailableWith(setOf(ModelRole.CHAT_FALLBACK)))
    }

    @Test
    fun drillDurationIsSpeakingTimeRoundedUpPlusFeedback() {
        assertEquals(5, PracticeActivityCatalog.byId("drill:explain_60s")!!.estimatedMinutes)
        assertEquals(6, PracticeActivityCatalog.byId("drill:explain_120s")!!.estimatedMinutes)
        assertEquals(6, PracticeActivityCatalog.byId("drill:summarize_idea")!!.estimatedMinutes)
    }
}
