package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressAggregatorTest {

    private fun skill(id: String, level: Double?, category: SkillCategory = SkillCategory.COMMUNICATION) = Skill(
        id = id, category = category, name = id, level = level, isProvisional = level == null,
        observationCount = if (level == null) 1 else 4, sessionCount = if (level == null) 1 else 2
    )

    private fun overview(
        preferences: LearningPreferences = LearningPreferences.DEFAULT,
        skills: List<Skill> = emptyList(),
        observations: List<SkillObservation> = emptyList(),
        sessions: List<Session> = emptyList(),
        attempts: List<ExerciseAttempt> = emptyList()
    ) = ProgressAggregator.overview(preferences, skills, observations, sessions, attempts, PracticeActivityCatalog.ALL)

    @Test
    fun noDataMeansNoLevelsAndAHiddenCombinedScore() {
        val result = overview()
        assertEquals(FocusArea.entries, result.areas.map { it.area })
        assertTrue(result.areas.all { it.level == null })
        assertEquals(CombinedProgress.Hidden, result.combined)
    }

    @Test
    fun provisionalSkillsNeverCount() {
        val result = overview(skills = listOf(skill("clarity", null)))
        val area = result.forArea(FocusArea.CLARITY_STRUCTURE)
        assertNull(area.level)
        assertEquals(1, area.provisionalSkills)
        assertEquals(CombinedProgress.Hidden, result.combined)
    }

    @Test
    fun anAreasLevelIsTheMeanOfItsOwnEstablishedSkillsOnly() {
        val result = overview(skills = listOf(
            skill("clarity", 3.0), skill("conciseness", 4.0), // clarity and structure
            skill("grammar", 2.0) // language
        ))
        assertEquals(3.5, result.forArea(FocusArea.CLARITY_STRUCTURE).level!!, 0.0)
        assertEquals(2.0, result.forArea(FocusArea.LANGUAGE).level!!, 0.0)
        assertNull(result.forArea(FocusArea.STORYTELLING).level)
    }

    @Test
    fun oneAreaWithDataGivesAProvisionalCombinedEqualToThatArea() {
        val result = overview(skills = listOf(skill("clarity", 3.0), skill("transitions", 4.0)))
        assertEquals(CombinedProgress.Shown(3.5, setOf(FocusArea.CLARITY_STRUCTURE), isProvisional = true), result.combined)
    }

    @Test
    fun anAreaWithNoDataIsLeftOutNeverCountedAsZero() {
        val result = overview(skills = listOf(skill("storytelling", 4.0)))
        assertEquals(4.0, (result.combined as CombinedProgress.Shown).level, 0.0)
    }

    @Test
    fun combinedIsThePriorityWeightedMean() {
        val prefs = LearningPreferences.DEFAULT.withWeight(FocusArea.CLARITY_STRUCTURE, 40) // the others get 20 each
        val result = overview(preferences = prefs, skills = listOf(skill("clarity", 4.0), skill("storytelling", 2.0)))
        // (40 × 4.0 + 20 × 2.0) / 60 = 3.33
        assertEquals(
            CombinedProgress.Shown(3.33, setOf(FocusArea.CLARITY_STRUCTURE, FocusArea.STORYTELLING), isProvisional = true),
            result.combined
        )
    }

    @Test
    fun aDisabledAreaIsExcludedFromCombinedButStillReported() {
        val prefs = LearningPreferences.DEFAULT.withAreaEnabled(FocusArea.STORYTELLING, false)
        val result = overview(preferences = prefs, skills = listOf(skill("clarity", 4.0), skill("storytelling", 2.0)))
        assertEquals(CombinedProgress.Shown(4.0, setOf(FocusArea.CLARITY_STRUCTURE), isProvisional = true), result.combined)
        assertFalse(result.forArea(FocusArea.STORYTELLING).enabled)
        assertEquals(2.0, result.forArea(FocusArea.STORYTELLING).level!!, 0.0)
    }

    @Test
    fun combinedIsNotProvisionalWhenEveryEnabledAreaHasData() {
        val prefs = LearningPreferences.DEFAULT
            .withAreaEnabled(FocusArea.DELIVERY, false).withAreaEnabled(FocusArea.LANGUAGE, false)
        val result = overview(preferences = prefs, skills = listOf(skill("clarity", 4.0), skill("storytelling", 2.0)))
        assertEquals(3.0, (result.combined as CombinedProgress.Shown).level, 0.0)
        assertFalse(result.combined.isProvisional)
    }

    @Test
    fun speechMetricsAndOldInterviewSkillsAreNeverAveragedIntoABand() {
        val result = overview(skills = listOf(
            skill("pace_wpm", 150.0, SkillCategory.SPEECH),
            skill("articulation", 3.0),
            skill("depth", 2.0, SkillCategory.COMMUNICATION) // not a dimension of any area
        ))
        assertEquals(3.0, result.forArea(FocusArea.DELIVERY).level!!, 0.0)
        assertEquals(1, result.forArea(FocusArea.DELIVERY).establishedSkills)
        assertEquals(1, result.areas.sumOf { it.establishedSkills })
    }

    @Test
    fun practiceDoneIsCountedSeparatelyFromSkill() {
        val result = overview(
            attempts = listOf(
                ExerciseAttempt("a1", "explain_60s", completedAt = 1),
                ExerciseAttempt("a2", "star_story", completedAt = 2),
                ExerciseAttempt("a3", "no_fillers", completedAt = 3)
            ),
            sessions = listOf(
                Session("c1", SessionType.CHAT, "free_chat"),
                Session("c2", SessionType.CHAT, "free_chat", status = SessionStatus.CANCELLED),
                Session("i1", SessionType.INTERVIEW, "technical", status = SessionStatus.COMPLETED), // old: not counted
                Session("p1", SessionType.PRACTICE, "explain_60s", status = SessionStatus.COMPLETED)
            )
        )
        assertEquals(1, result.forArea(FocusArea.CLARITY_STRUCTURE).activitiesCompleted)
        assertEquals(1, result.forArea(FocusArea.STORYTELLING).activitiesCompleted)
        assertEquals(1, result.forArea(FocusArea.DELIVERY).activitiesCompleted)
        assertEquals(1, result.forArea(FocusArea.LANGUAGE).activitiesCompleted) // the chat
        assertTrue("practice alone measures nothing", result.areas.all { it.level == null })
        assertEquals(CombinedProgress.Hidden, result.combined)
    }

    @Test
    fun sessionsAssessedCountsDistinctSessionsWithObservationsInTheArea() {
        val observations = listOf(
            SkillObservation("o1", "clarity", "s1", 3.0, 1, "q"),
            SkillObservation("o2", "clarity", "s1", 3.0, 2, "q"),
            SkillObservation("o3", "clarity", "s2", 3.0, 3, "q"),
            SkillObservation("o4", "storytelling", "s3", 3.0, 4, "q")
        )
        val result = overview(
            skills = listOf(skill("clarity", 3.0), skill("storytelling", null)),
            observations = observations
        )
        assertEquals(2, result.forArea(FocusArea.CLARITY_STRUCTURE).sessionsAssessed)
        assertEquals(1, result.forArea(FocusArea.STORYTELLING).sessionsAssessed)
        assertTrue(result.forArea(FocusArea.CLARITY_STRUCTURE).hasData)
    }
}
