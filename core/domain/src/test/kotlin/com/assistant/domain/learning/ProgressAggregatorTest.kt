package com.assistant.domain.learning

import com.assistant.domain.common.LearningTrack
import com.assistant.domain.interview.InterviewMode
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

    private fun skill(id: String, category: SkillCategory, level: Double?) = Skill(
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
        assertNull(result.communication.level)
        assertNull(result.interview.level)
        assertEquals(CombinedProgress.Hidden, result.combined)
    }

    @Test
    fun provisionalSkillsNeverCount() {
        val result = overview(skills = listOf(skill("clarity", SkillCategory.COMMUNICATION, null)))
        assertNull(result.communication.level)
        assertEquals(1, result.communication.provisionalSkills)
        assertEquals(CombinedProgress.Hidden, result.combined)
    }

    @Test
    fun oneTrackWithDataGivesAProvisionalCombinedEqualToThatTrack() {
        val result = overview(skills = listOf(
            skill("clarity", SkillCategory.COMMUNICATION, 3.0),
            skill("grammar", SkillCategory.COMMUNICATION, 4.0)
        ))
        assertEquals(3.5, result.communication.level!!, 0.0)
        assertEquals(CombinedProgress.Shown(3.5, setOf(LearningTrack.COMMUNICATION), isProvisional = true), result.combined)
    }

    @Test
    fun aTrackWithNoDataIsLeftOutNeverCountedAsZero() {
        val result = overview(skills = listOf(skill("clarity", SkillCategory.COMMUNICATION, 4.0)))
        val combined = result.combined as CombinedProgress.Shown
        assertEquals(4.0, combined.level, 0.0)
    }

    @Test
    fun combinedIsThePriorityWeightedMean() {
        val prefs = LearningPreferences.DEFAULT.withWeight(LearningTrack.COMMUNICATION, 60)
        val result = overview(preferences = prefs, skills = listOf(
            skill("clarity", SkillCategory.COMMUNICATION, 4.0),
            skill("depth", SkillCategory.INTERVIEW_CONTENT, 2.0)
        ))
        // (0.6 × 4.0 + 0.4 × 2.0) = 3.2
        assertEquals(CombinedProgress.Shown(3.2, LearningTrack.entries.toSet(), isProvisional = false), result.combined)
    }

    @Test
    fun aDisabledTrackIsExcludedFromCombinedButStillReported() {
        val prefs = LearningPreferences.DEFAULT.withTrackEnabled(LearningTrack.INTERVIEW, false)
        val result = overview(preferences = prefs, skills = listOf(
            skill("clarity", SkillCategory.COMMUNICATION, 4.0),
            skill("depth", SkillCategory.INTERVIEW_CONTENT, 2.0)
        ))
        assertEquals(CombinedProgress.Shown(4.0, setOf(LearningTrack.COMMUNICATION), isProvisional = false), result.combined)
        assertFalse(result.interview.enabled)
        assertEquals(2.0, result.interview.level!!, 0.0)
    }

    @Test
    fun speechMetricsAreNeverAveragedIntoABand() {
        val result = overview(skills = listOf(
            skill("pace_wpm", SkillCategory.SPEECH, 150.0),
            skill("clarity", SkillCategory.COMMUNICATION, 3.0)
        ))
        assertEquals(3.0, result.communication.level!!, 0.0)
        assertEquals(1, result.communication.establishedSkills)
    }

    @Test
    fun topicKnowledgeCountsTowardsInterview() {
        val result = overview(skills = listOf(skill("algorithms", SkillCategory.TOPIC_KNOWLEDGE, 2.5)))
        assertEquals(2.5, result.interview.level!!, 0.0)
    }

    @Test
    fun practiceDoneIsCountedSeparatelyFromSkill() {
        val result = overview(
            attempts = listOf(
                ExerciseAttempt("a1", "explain_60s", completedAt = 1),
                ExerciseAttempt("a2", "star_story", completedAt = 2)
            ),
            sessions = listOf(
                Session("c1", SessionType.CHAT, "free_chat"),
                Session("i1", SessionType.INTERVIEW, "technical", status = SessionStatus.COMPLETED),
                Session("i2", SessionType.INTERVIEW, "technical", status = SessionStatus.CANCELLED),
                Session("p1", SessionType.PRACTICE, "explain_60s", status = SessionStatus.COMPLETED)
            )
        )
        assertEquals(2, result.communication.activitiesCompleted) // explain_60s + chat
        assertEquals(2, result.interview.activitiesCompleted) // star_story + completed interview
        assertNull("practice alone measures nothing", result.communication.level)
        assertEquals(CombinedProgress.Hidden, result.combined)
    }

    @Test
    fun interviewByModeUsesOnlyThatModesSessionsAndItsOwnProvisionalRule() {
        val sessions = listOf(
            Session("t1", SessionType.INTERVIEW, "technical"),
            Session("t2", SessionType.INTERVIEW, "technical"),
            Session("b1", SessionType.INTERVIEW, "behavioural")
        )
        fun obs(id: String, session: String, score: Double) =
            SkillObservation(id, "depth", session, score, timestamp = id.hashCode().toLong(), evidence = "q")
        val observations = listOf(obs("o1", "t1", 2.0), obs("o2", "t1", 2.0), obs("o3", "t2", 2.0), obs("o4", "b1", 5.0))

        val byMode = overview(
            skills = listOf(skill("depth", SkillCategory.INTERVIEW_CONTENT, 2.75)),
            observations = observations,
            sessions = sessions
        ).interviewByMode.associateBy { it.mode }

        assertEquals(2.0, byMode.getValue(InterviewMode.TECHNICAL).level!!, 0.0)
        assertEquals(2, byMode.getValue(InterviewMode.TECHNICAL).sessionsAssessed)
        assertNull("one behavioural answer is not enough", byMode.getValue(InterviewMode.BEHAVIOURAL).level)
        assertNull(byMode.getValue(InterviewMode.SCENARIO).level)
    }

    @Test
    fun sessionsAssessedCountsDistinctSessionsWithObservationsInTheTrack() {
        val observations = listOf(
            SkillObservation("o1", "clarity", "s1", 3.0, 1, "q"),
            SkillObservation("o2", "clarity", "s1", 3.0, 2, "q"),
            SkillObservation("o3", "clarity", "s2", 3.0, 3, "q"),
            SkillObservation("o4", "depth", "s3", 3.0, 4, "q")
        )
        val result = overview(
            skills = listOf(skill("clarity", SkillCategory.COMMUNICATION, 3.0), skill("depth", SkillCategory.INTERVIEW_CONTENT, null)),
            observations = observations
        )
        assertEquals(2, result.communication.sessionsAssessed)
        assertEquals(1, result.interview.sessionsAssessed)
        assertTrue(result.communication.hasData)
    }
}
