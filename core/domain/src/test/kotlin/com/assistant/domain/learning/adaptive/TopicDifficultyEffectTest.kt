package com.assistant.domain.learning.adaptive

import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.PracticeActivityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicDifficultyEffectTest {

    private fun assessment(kind: AssessmentKind, bands: Map<String, Int>, notAssessable: List<String> = emptyList()) = AssessmentRecord(
        id = "a1", turnId = "t1", kind = kind,
        rubricId = "r", rubricVersion = "1", packId = "p", packVersion = "1", promptVersion = "1",
        modelId = "m", samplingParameters = "{}", evidence = emptyList(), confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(dimensions = bands.map { (k, b) -> DimensionScore(k, b, listOf("q")) }, notAssessable = notAssessable),
        createdAtMs = 42L
    )

    // --- Topic knowledge ---

    @Test
    fun topicsAreNormalisedIntoOneSkillId() {
        assertEquals("topic:system design", TopicKnowledge.skillId("  System-Design! "))
        assertEquals(TopicKnowledge.skillId("system design"), TopicKnowledge.skillId("SYSTEM   design"))
        assertNull(TopicKnowledge.skillId(" -- "))
    }

    @Test
    fun aContentAssessmentGivesOneTopicObservationAtTheMeanBand() {
        val obs = TopicKnowledge.observationFor(
            assessment(AssessmentKind.CONTENT, mapOf("depth" to 4, "accuracy" to 2, "skipped" to 1), notAssessable = listOf("skipped")),
            "s1", "Databases"
        )!!
        assertEquals("a1:topic", obs.id)
        assertEquals("topic:databases", obs.skillId)
        assertEquals(3.0, obs.score, 1e-9)
        assertEquals(42L, obs.timestamp)
        assertEquals("t1", obs.turnId)
    }

    @Test
    fun communicationAssessmentsAndMissingTopicsGiveNone() {
        assertNull(TopicKnowledge.observationFor(assessment(AssessmentKind.COMMUNICATION, mapOf("clarity" to 4)), "s1", "Databases"))
        assertNull(TopicKnowledge.observationFor(assessment(AssessmentKind.CONTENT, mapOf("depth" to 4)), "s1", null))
    }

    // --- Difficulty range ---

    @Test
    fun theHighestLevelThatHoldsAcrossTwoInterviewsIsReported() {
        val answers = listOf(
            DifficultyAnswer("i1", InterviewDifficulty.EASY, 4.0), DifficultyAnswer("i1", InterviewDifficulty.EASY, 4.0),
            DifficultyAnswer("i2", InterviewDifficulty.EASY, 3.0),
            DifficultyAnswer("i2", InterviewDifficulty.MEDIUM, 3.0), DifficultyAnswer("i3", InterviewDifficulty.MEDIUM, 3.0),
            DifficultyAnswer("i3", InterviewDifficulty.MEDIUM, 3.5),
            DifficultyAnswer("i4", InterviewDifficulty.HARD, 2.0), DifficultyAnswer("i4", InterviewDifficulty.HARD, 2.0),
            DifficultyAnswer("i5", InterviewDifficulty.HARD, 2.5)
        )
        val result = DifficultyRange.compute(answers)
        assertEquals(InterviewDifficulty.MEDIUM, result.highestHolding)
        assertEquals(DifficultyRangeResult.Stats(3, 2, 2.1666666666666665), result.byDifficulty[InterviewDifficulty.HARD])
    }

    @Test
    fun goodAnswersFromOneInterviewDoNotHold() {
        val answers = List(4) { DifficultyAnswer("i1", InterviewDifficulty.HARD, 5.0) }
        assertNull(DifficultyRange.compute(answers).highestHolding)
    }

    // --- Exercise effect ---

    private val day = ReviewCard.DAY_MS
    private val transitions = PracticeActivityCatalog.byId("drill:practise_transitions")!!
    private val skill = transitions.targetSkills.first()
    private fun obs(id: String, at: Long, score: Double) = SkillObservation(id, skill, "s", score, at, "")

    @Test
    fun aDrillPractisedThreeTimesShowsBeforeAndSinceMeans() {
        val first = 30 * day
        val attempts = (0 until 3).map { ExerciseAttempt("a$it", transitions.exerciseId!!, completedAt = first + it * day) }
        val observations = listOf(
            obs("old", first - 20 * day, 1.0), // outside the 14-day window
            obs("b1", first - 3 * day, 2.0), obs("b2", first - 2 * day, 2.0), obs("b3", first - day, 3.0),
            obs("s1", first, 3.0), obs("s2", first + day, 4.0), obs("s3", first + 2 * day, 4.0)
        )
        val effect = ExerciseEffect.compute(listOf(transitions), attempts, observations).single()
        assertEquals(3, effect.beforeCount)
        assertEquals(7.0 / 3, effect.beforeMean, 1e-9)
        assertEquals(11.0 / 3, effect.sinceMean, 1e-9)
        assertEquals(4.0 / 3, effect.change, 1e-9)
    }

    @Test
    fun tooFewAttemptsOrObservationsShowNothing() {
        val attempts = (0 until 2).map { ExerciseAttempt("a$it", transitions.exerciseId!!, completedAt = 30 * day) }
        assertTrue(ExerciseEffect.compute(listOf(transitions), attempts, emptyList()).isEmpty())
        val enough = (0 until 3).map { ExerciseAttempt("a$it", transitions.exerciseId!!, completedAt = 30 * day) }
        assertTrue(ExerciseEffect.compute(listOf(transitions), enough, listOf(obs("s1", 30 * day, 4.0))).isEmpty())
    }

    // --- Topic suggestions (decision 60, A6) ---

    @Test
    fun weakTopicsComeFirstThenRecentOnes() {
        fun topic(name: String, level: Double?, provisional: Boolean, at: Long) = com.assistant.domain.learning.Skill(
            "topic:$name", com.assistant.domain.learning.SkillCategory.TOPIC_KNOWLEDGE, name.replaceFirstChar { it.uppercase() },
            level = level, isProvisional = provisional, lastAssessedAt = at
        )
        val skills = listOf(
            topic("caching", 4.0, false, at = 5), topic("queues", null, true, at = 9),
            topic("databases", 2.5, false, at = 1), topic("networking", 1.5, false, at = 2),
            com.assistant.domain.learning.Skill("clarity", com.assistant.domain.learning.SkillCategory.COMMUNICATION, "Clarity")
        )
        val suggestions = TopicKnowledge.suggestions(skills)
        assertEquals(listOf("Networking", "Databases", "Queues", "Caching"), suggestions.map { it.topic })
        assertEquals(listOf(true, true, false, false), suggestions.map { it.isWeak })
        assertNull(suggestions[2].level)
    }
}
