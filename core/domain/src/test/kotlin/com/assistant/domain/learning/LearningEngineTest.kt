package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningEngineTest {

    // --- Hard Rule 6 / F10.3: One isolated response never changes a skill score ---

    @Test
    fun testHardRule6_SingleObservationLeavesSkillProvisionalWithNullLevel() {
        val obs = listOf(
            SkillObservation(
                id = "obs-1",
                skillId = "clarity",
                sessionId = "session-1",
                score = 4.0,
                timestamp = 1000L,
                evidence = "Clear concise explanation."
            )
        )

        val skill = LearningEngine.computeSkillStatus("clarity", SkillCategory.COMMUNICATION, "Clarity", obs)

        assertTrue("Single observation must leave skill provisional", skill.isProvisional)
        assertNull("Single observation must not set a level (Hard Rule 6)", skill.level)
        assertEquals(1, skill.observationCount)
        assertEquals(1, skill.sessionCount)
        assertEquals(SkillTrend.INSUFFICIENT_DATA, skill.trend)
    }

    @Test
    fun testHardRule6_TwoObservationsFromSameSessionLeavesSkillProvisional() {
        val obs = listOf(
            SkillObservation("obs-1", "clarity", "session-1", score = 4.0, timestamp = 1000L, evidence = "Good"),
            SkillObservation("obs-2", "clarity", "session-1", score = 3.0, timestamp = 1100L, evidence = "Okay")
        )

        val skill = LearningEngine.computeSkillStatus("clarity", SkillCategory.COMMUNICATION, "Clarity", obs)

        assertTrue("Observations from only 1 session must leave skill provisional", skill.isProvisional)
        assertNull("Level must remain null", skill.level)
        assertEquals(2, skill.observationCount)
        assertEquals(1, skill.sessionCount)
    }

    @Test
    fun testHardRule6_TwoObservationsFromTwoSessionsLeavesSkillProvisional() {
        // Needs AT LEAST 3 observations from AT LEAST 2 sessions
        val obs = listOf(
            SkillObservation("obs-1", "clarity", "session-1", score = 4.0, timestamp = 1000L, evidence = "Good"),
            SkillObservation("obs-2", "clarity", "session-2", score = 4.0, timestamp = 2000L, evidence = "Good")
        )

        val skill = LearningEngine.computeSkillStatus("clarity", SkillCategory.COMMUNICATION, "Clarity", obs)

        assertTrue("Fewer than 3 observations must remain provisional", skill.isProvisional)
        assertNull("Level must remain null", skill.level)
        assertEquals(2, skill.observationCount)
        assertEquals(2, skill.sessionCount)
    }

    @Test
    fun testHardRule6_ThreeObservationsFromSingleSessionLeavesSkillProvisional() {
        val obs = listOf(
            SkillObservation("obs-1", "clarity", "session-1", score = 4.0, timestamp = 1000L, evidence = "A"),
            SkillObservation("obs-2", "clarity", "session-1", score = 3.0, timestamp = 1100L, evidence = "B"),
            SkillObservation("obs-3", "clarity", "session-1", score = 5.0, timestamp = 1200L, evidence = "C")
        )

        val skill = LearningEngine.computeSkillStatus("clarity", SkillCategory.COMMUNICATION, "Clarity", obs)

        assertTrue("Three observations from only 1 session must remain provisional", skill.isProvisional)
        assertNull("Level must remain null", skill.level)
        assertEquals(3, skill.observationCount)
        assertEquals(1, skill.sessionCount)
    }

    @Test
    fun testProvisionalRuleSatisfied_ThreeObservationsFromTwoSessionsEstablishesLevel() {
        val obs = listOf(
            SkillObservation("obs-1", "clarity", "session-1", score = 2.0, timestamp = 1000L, evidence = "A"),
            SkillObservation("obs-2", "clarity", "session-1", score = 3.0, timestamp = 1100L, evidence = "B"),
            SkillObservation("obs-3", "clarity", "session-2", score = 4.0, timestamp = 2000L, evidence = "C")
        )

        val skill = LearningEngine.computeSkillStatus("clarity", SkillCategory.COMMUNICATION, "Clarity", obs)

        assertFalse("At least 3 observations from at least 2 sessions establishes non-provisional skill", skill.isProvisional)
        assertNotNull("Skill level must now be calculated", skill.level)
        // With alpha=0.20, latest obs (4.0) has weight 1.0, obs-2 (3.0) has weight 0.8, obs-1 (2.0) has weight 0.64
        // (4*1.0 + 3*0.8 + 2*0.64) / (1 + 0.8 + 0.64) = (4.0 + 2.4 + 1.28) / 2.44 = 7.68 / 2.44 = 3.15
        assertEquals(3.15, skill.level!!, 0.05)
        assertEquals(3, skill.observationCount)
        assertEquals(2, skill.sessionCount)
        assertTrue("Spread should be non-zero", skill.spread > 0.0)
    }

    // --- Improvement and Regression rule ---

    @Test
    fun testTrend_FewerThanSixObservationsIsInsufficientData() {
        val obs = (1..5).map { i ->
            SkillObservation("obs-$i", "logic", "session-$i", score = 3.0, timestamp = i * 1000L, evidence = "E")
        }

        val skill = LearningEngine.computeSkillStatus("logic", SkillCategory.COMMUNICATION, "Logic", obs)
        assertEquals(SkillTrend.INSUFFICIENT_DATA, skill.trend)
    }

    @Test
    fun testTrend_ImprovingFlaggedWhenDeltaAtLeastOneBand() {
        // Prior 3: 2.0, 2.0, 2.0 (mean = 2.0)
        // Recent 3: 4.0, 4.0, 4.0 (mean = 4.0, delta = +2.0 >= 1.0)
        val obs = listOf(
            SkillObservation("o1", "logic", "s1", 2.0, 1000L, "e"),
            SkillObservation("o2", "logic", "s2", 2.0, 2000L, "e"),
            SkillObservation("o3", "logic", "s3", 2.0, 3000L, "e"),
            SkillObservation("o4", "logic", "s4", 4.0, 4000L, "e"),
            SkillObservation("o5", "logic", "s5", 4.0, 5000L, "e"),
            SkillObservation("o6", "logic", "s6", 4.0, 6000L, "e")
        )

        val skill = LearningEngine.computeSkillStatus("logic", SkillCategory.COMMUNICATION, "Logic", obs)
        assertEquals(SkillTrend.IMPROVING, skill.trend)
    }

    @Test
    fun testTrend_RegressingFlaggedWhenDeltaNegativeOneBand() {
        // Prior 3: 4.0, 4.0, 4.0 (mean = 4.0)
        // Recent 3: 2.5, 2.5, 2.5 (mean = 2.5, delta = -1.5 <= -1.0)
        val obs = listOf(
            SkillObservation("o1", "logic", "s1", 4.0, 1000L, "e"),
            SkillObservation("o2", "logic", "s2", 4.0, 2000L, "e"),
            SkillObservation("o3", "logic", "s3", 4.0, 3000L, "e"),
            SkillObservation("o4", "logic", "s4", 2.5, 4000L, "e"),
            SkillObservation("o5", "logic", "s5", 2.5, 5000L, "e"),
            SkillObservation("o6", "logic", "s6", 2.5, 6000L, "e")
        )

        val skill = LearningEngine.computeSkillStatus("logic", SkillCategory.COMMUNICATION, "Logic", obs)
        assertEquals(SkillTrend.REGRESSING, skill.trend)
    }

    @Test
    fun testTrend_StableWhenDeltaWithinOneBand() {
        val obs = listOf(
            SkillObservation("o1", "logic", "s1", 3.0, 1000L, "e"),
            SkillObservation("o2", "logic", "s2", 3.0, 2000L, "e"),
            SkillObservation("o3", "logic", "s3", 3.0, 3000L, "e"),
            SkillObservation("o4", "logic", "s4", 3.5, 4000L, "e"),
            SkillObservation("o5", "logic", "s5", 3.5, 5000L, "e"),
            SkillObservation("o6", "logic", "s6", 3.5, 6000L, "e")
        )

        val skill = LearningEngine.computeSkillStatus("logic", SkillCategory.COMMUNICATION, "Logic", obs)
        assertEquals(SkillTrend.STABLE, skill.trend)
    }

    // --- Recurring pattern rule ---

    @Test
    fun testRecurringMistake_DetectedInThreeOfLastEightSessions() {
        val sessions = (1..8).map { "session-$it" }
        val occurrences = listOf(
            ProblemOccurrence("rambling", "session-2", "Turned into a long tangent", 2000L),
            ProblemOccurrence("rambling", "session-5", "Rambled without closing", 5000L),
            ProblemOccurrence("rambling", "session-7", "Failed to summarize point", 7000L)
        )

        val candidates = LearningEngine.detectRecurringMistakes(
            occurrences = occurrences,
            existingMemoryItems = emptyList(),
            recentSessionIdsInOrder = sessions
        )

        assertEquals(1, candidates.size)
        val candidate = candidates[0]
        assertEquals("rambling", candidate.problemKey)
        assertEquals(3, candidate.sessionIds.size)
        assertTrue(candidate.suggestedContent.contains("rambling"))
    }

    @Test
    fun testRecurringMistake_IgnoredIfFewerThanThreeSessions() {
        val sessions = (1..8).map { "session-$it" }
        val occurrences = listOf(
            ProblemOccurrence("rambling", "session-2", "Long tangent", 2000L),
            ProblemOccurrence("rambling", "session-5", "Rambled", 5000L)
        )

        val candidates = LearningEngine.detectRecurringMistakes(
            occurrences = occurrences,
            existingMemoryItems = emptyList(),
            recentSessionIdsInOrder = sessions
        )

        assertTrue("Fewer than 3 sessions should not create recurring mistake", candidates.isEmpty())
    }

    @Test
    fun testRecurringMistake_IgnoredIfOutsideLastEightSessions() {
        // 10 sessions total; problem was in sessions 1, 2, and 3.
        // Last 8 sessions are 3..10, so only session 3 is in window (count = 1 < 3)
        val sessions = (1..10).map { "session-$it" }
        val occurrences = listOf(
            ProblemOccurrence("rambling", "session-1", "Long tangent", 1000L),
            ProblemOccurrence("rambling", "session-2", "Rambled", 2000L),
            ProblemOccurrence("rambling", "session-3", "Rambled again", 3000L)
        )

        val candidates = LearningEngine.detectRecurringMistakes(
            occurrences = occurrences,
            existingMemoryItems = emptyList(),
            recentSessionIdsInOrder = sessions
        )

        assertTrue("Occurrences outside the 8-session window must not trigger pattern", candidates.isEmpty())
    }

    @Test
    fun testRecurringMistake_SuppressionRule_RejectedItemIsNeverRecreated() {
        val sessions = (1..8).map { "session-$it" }
        val occurrences = listOf(
            ProblemOccurrence("rambling", "session-2", "Long tangent", 2000L),
            ProblemOccurrence("rambling", "session-5", "Rambled", 5000L),
            ProblemOccurrence("rambling", "session-7", "Rambled again", 7000L)
        )

        val existingRejected = listOf(
            MemoryItem(
                id = "mem-1",
                type = MemoryItemType.RECURRING_MISTAKE,
                status = MemoryItemStatus.REJECTED,
                content = "Watch for recurring issue: rambling.",
                skillId = "rambling",
                createdAt = 1000L,
                updatedAt = 1000L
            )
        )

        val candidates = LearningEngine.detectRecurringMistakes(
            occurrences = occurrences,
            existingMemoryItems = existingRejected,
            recentSessionIdsInOrder = sessions
        )

        assertTrue("Rejected item must suppress pattern recreation (F10.5)", candidates.isEmpty())
    }

    // --- Spaced Repetition / Leitner Cards ---

    @Test
    fun testLeitnerSchedule_InitialCreationAndPromotion() {
        val now = 100_000L
        val card = LearningEngine.createReviewCard("clarity", null, now)

        assertEquals(1, card.box)
        assertEquals(now + 1 * 24 * 3600 * 1000L, card.nextReviewDue)

        // Success promotes to box 2 (3 days)
        val cardBox2 = LearningEngine.updateReviewCard(card, isSuccess = true, nowMs = now + 1000L)
        assertEquals(2, cardBox2.box)
        assertEquals(now + 1000L + 3 * 24 * 3600 * 1000L, cardBox2.nextReviewDue)
        assertEquals(1, cardBox2.consecutiveSuccesses)

        // Success promotes to box 3 (7 days)
        val cardBox3 = LearningEngine.updateReviewCard(cardBox2, isSuccess = true, nowMs = now + 2000L)
        assertEquals(3, cardBox3.box)
        assertEquals(now + 2000L + 7 * 24 * 3600 * 1000L, cardBox3.nextReviewDue)

        // Success promotes to box 4 (14 days)
        val cardBox4 = LearningEngine.updateReviewCard(cardBox3, isSuccess = true, nowMs = now + 3000L)
        assertEquals(4, cardBox4.box)
        assertEquals(now + 3000L + 14 * 24 * 3600 * 1000L, cardBox4.nextReviewDue)

        // Success promotes to box 5 (30 days)
        val cardBox5 = LearningEngine.updateReviewCard(cardBox4, isSuccess = true, nowMs = now + 4000L)
        assertEquals(5, cardBox5.box)
        assertEquals(now + 4000L + 30 * 24 * 3600 * 1000L, cardBox5.nextReviewDue)

        // Additional success caps at box 5
        val cardStillBox5 = LearningEngine.updateReviewCard(cardBox5, isSuccess = true, nowMs = now + 5000L)
        assertEquals(5, cardStillBox5.box)
    }

    @Test
    fun testLeitnerSchedule_FailureResetsToBoxOne() {
        val cardInBox4 = ReviewCard(
            id = "c1",
            skillId = "clarity",
            box = 4,
            nextReviewDue = 50000L,
            consecutiveSuccesses = 3
        )

        val resetCard = LearningEngine.updateReviewCard(cardInBox4, isSuccess = false, nowMs = 60000L)
        assertEquals("Failure must reset box to 1", 1, resetCard.box)
        assertEquals(0, resetCard.consecutiveSuccesses)
        assertEquals(60000L + 1 * 24 * 3600 * 1000L, resetCard.nextReviewDue)
    }

    // --- Exercise Recommendation Ranking ---

    @Test
    fun testExerciseRecommendation_DueReviewCardsRankFirstThenWeakestSkillsThenUnpractised() {
        val now = 1_000_000L

        val exercises = listOf(
            PracticeExercise("ex-clarity", "Clarity Drill", "Desc", 60, "Prompt A", targetSkills = listOf("clarity")),
            PracticeExercise("ex-logic", "Logic Drill", "Desc", 60, "Prompt B", targetSkills = listOf("logical_structure")),
            PracticeExercise("ex-story", "Story Drill", "Desc", 60, "Prompt C", targetSkills = listOf("storytelling")),
            PracticeExercise("ex-unrelated", "General Drill", "Desc", 60, "Prompt D", targetSkills = emptyList())
        )

        val reviewCards = listOf(
            ReviewCard("rc-logic", "logical_structure", box = 1, nextReviewDue = now - 5000L) // Overdue!
        )

        val skills = listOf(
            Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = 2.1, isProvisional = false), // Weakest established skill
            Skill("storytelling", SkillCategory.COMMUNICATION, "Storytelling", level = null, isProvisional = true) // Provisional (ignored for weak rank)
        )

        val attempts = listOf(
            ExerciseAttempt("att-1", "ex-logic", completedAt = now - 10000L)
        )

        val recommendations = LearningEngine.rankExerciseRecommendations(
            availableExercises = exercises,
            skills = skills,
            reviewCards = reviewCards,
            attempts = attempts,
            nowMs = now,
            limit = 3
        )

        assertEquals(3, recommendations.size)
        // 1. Due review card (logic)
        assertEquals("ex-logic", recommendations[0].exerciseId)
        assertEquals(1, recommendations[0].priority)
        assertTrue(recommendations[0].reason.contains("Review drill due"))

        // 2. Weakest non-provisional skill (clarity)
        assertEquals("ex-clarity", recommendations[1].exerciseId)
        assertEquals(2, recommendations[1].priority)
        assertTrue(recommendations[1].reason.contains("Focus area"))

        // 3. Unpractised exercise (story)
        assertEquals("ex-story", recommendations[2].exerciseId)
        assertEquals(3, recommendations[2].priority)
    }

    // --- Speech Baseline Computation ---

    @Test
    fun testSpeechBaseline_RequiresAtLeastFiveSessionsAndComputesIqr() {
        // Less than 5 sessions
        assertNull(LearningEngine.computeMetricBaseline(listOf(120.0, 130.0, 140.0, 150.0), sessionCount = 4))

        // 5 sessions: 100, 120, 130, 140, 160
        val baseline = LearningEngine.computeMetricBaseline(
            listOf(100.0, 120.0, 130.0, 140.0, 160.0),
            sessionCount = 5
        )
        assertNotNull(baseline)
        assertEquals(130.0, baseline!!.median, 0.01)
        assertEquals(5, baseline.sessionCount)
        assertTrue(baseline.iqr > 0.0)
    }

    // --- User Profile Prompt Section & Hard Rule 7 ---

    @Test
    fun testUserProfilePrompt_OnlyIncludesConfirmedItemsAndEstablishedSkills() {
        val items = listOf(
            MemoryItem("m1", MemoryItemType.GOAL, MemoryItemStatus.CONFIRMED, "Target senior engineer role", createdAt = 1L, updatedAt = 1L),
            MemoryItem("m2", MemoryItemType.RECURRING_MISTAKE, MemoryItemStatus.CONFIRMED, "Rushes into code without design", createdAt = 1L, updatedAt = 1L),
            MemoryItem("m3", MemoryItemType.PREFERENCE, MemoryItemStatus.SUGGESTED, "Suggested: prefers bullet points", createdAt = 1L, updatedAt = 1L),
            MemoryItem("m4", MemoryItemType.RECURRING_MISTAKE, MemoryItemStatus.REJECTED, "Rejected mistake", createdAt = 1L, updatedAt = 1L)
        )

        val skills = listOf(
            Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = 4.2, isProvisional = false, sessionCount = 4),
            Skill("logic", SkillCategory.COMMUNICATION, "Logic", level = null, isProvisional = true, sessionCount = 1)
        )

        val section = LearningEngine.buildUserProfilePromptSection(items, skills, maxTokens = 250)

        assertTrue(section.contains("Target senior engineer role"))
        assertTrue(section.contains("Rushes into code without design"))
        assertTrue(section.contains("Clarity: level 4.2/5.0"))

        assertFalse("SUGGESTED items must be excluded", section.contains("Suggested: prefers bullet points"))
        assertFalse("REJECTED items must be excluded", section.contains("Rejected mistake"))
        assertFalse("Provisional skills must be excluded", section.contains("Logic"))
    }

    @Test
    fun testHardRule7_ForbiddenPsychologicalTermsRejected() {
        assertTrue(LearningEngine.containsForbiddenPsychologicalTerms("Candidate seemed nervous and insecure"))
        assertTrue(LearningEngine.containsForbiddenPsychologicalTerms("User lacks confidence in responses"))
        assertTrue(LearningEngine.containsForbiddenPsychologicalTerms("Introverted personality style"))
        assertTrue(LearningEngine.containsForbiddenPsychologicalTerms("Candidate is very smart"))

        assertFalse(LearningEngine.containsForbiddenPsychologicalTerms("Delivered a clear and concise explanation"))
        assertFalse(LearningEngine.containsForbiddenPsychologicalTerms("Paced speech at 135 words per minute"))
    }
}
