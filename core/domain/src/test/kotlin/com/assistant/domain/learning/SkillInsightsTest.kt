package com.assistant.domain.learning

import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.PracticeActivityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Evidence, confidence and a suggested practice for a noticed skill (decision 133). Hard rule 6 holds. */
class SkillInsightsTest {

    private fun skill(
        observations: Int = 6,
        sessions: Int = 3,
        spread: Double = 0.5,
        provisional: Boolean = false,
        trend: SkillTrend = SkillTrend.STABLE,
        dismissed: Boolean = false
    ) = Skill(
        id = "clarity", category = SkillCategory.COMMUNICATION, name = "Clarity",
        level = if (provisional) null else 3.2, isProvisional = provisional,
        observationCount = observations, sessionCount = sessions, spread = spread,
        trend = trend, isDismissed = dismissed
    )

    private fun obs(id: Int, session: String, positive: Boolean) = SkillObservation(
        id = "o$id", skillId = "clarity", sessionId = session, score = if (positive) 4.0 else 2.0,
        timestamp = id.toLong(), evidence = "", isPositive = positive
    )

    private val trainsClarity = PracticeActivityCatalog.ALL[0].copy(targetSkills = listOf("clarity"), requiredModelRoles = emptySet())
    private val needsModel = PracticeActivityCatalog.ALL[1].copy(targetSkills = listOf("clarity"), requiredModelRoles = setOf(ModelRole.CHAT))
    private val unrelated = PracticeActivityCatalog.ALL[2].copy(targetSkills = listOf("other"))

    @Test
    fun aProvisionalSkillHasNoConfidenceHoweverManyObservationsItHas() {
        assertNull(SkillInsights.confidence(skill(observations = 9, sessions = 5, provisional = true)))
    }

    @Test
    fun confidenceRisesWithAnswersSessionsAndAgreement() {
        assertEquals(Confidence.LOW, SkillInsights.confidence(skill(observations = 3, sessions = 2)))
        assertEquals(Confidence.MODERATE, SkillInsights.confidence(skill(observations = 5, sessions = 3)))
        assertEquals(Confidence.HIGH, SkillInsights.confidence(skill(observations = 8, sessions = 4, spread = 0.75)))
    }

    @Test
    fun scatteredScoresHoldConfidenceBack() {
        // Plenty of answers and sessions, but they disagree: not high, and past the moderate limit not moderate.
        assertEquals(Confidence.MODERATE, SkillInsights.confidence(skill(observations = 9, sessions = 5, spread = 1.0)))
        assertEquals(Confidence.LOW, SkillInsights.confidence(skill(observations = 9, sessions = 5, spread = 1.5)))
    }

    @Test
    fun theSummaryCountsAnswersSessionsAndThoseThatFellShort() {
        val observations = listOf(
            obs(1, "a", false), obs(2, "a", false), obs(3, "b", true),
            obs(4, "c", false), obs(5, "c", false), obs(6, "c", true)
        )
        val summary = SkillInsights.summarise(skill(), observations)
        assertEquals(6, summary.observationCount)
        assertEquals(3, summary.sessionCount)
        assertEquals(4, summary.weakCount)
        assertEquals(Confidence.MODERATE, summary.confidence)
    }

    @Test
    fun aSuggestionNeedsARatedKeptSkillWithAWeakSpot() {
        val weak = SkillInsights.summarise(skill(), listOf(obs(1, "a", false)))
        val strong = SkillInsights.summarise(skill(), listOf(obs(1, "a", true)))
        val all = listOf(unrelated, needsModel, trainsClarity)

        assertEquals(trainsClarity, SkillInsights.suggestedActivity(skill(), weak, all))
        assertNull("no weak answer and no slide: nothing to fix", SkillInsights.suggestedActivity(skill(), strong, all))
        assertEquals(
            "a regressing trend is a reason even with no weak answer",
            trainsClarity,
            SkillInsights.suggestedActivity(skill(trend = SkillTrend.REGRESSING), strong, all)
        )
        assertNull("a dismissed skill steers nothing", SkillInsights.suggestedActivity(skill(dismissed = true), weak, all))
        assertNull(
            "a provisional skill has no rating to act on",
            SkillInsights.suggestedActivity(skill(provisional = true), SkillInsights.summarise(skill(provisional = true), listOf(obs(1, "a", false))), all)
        )
    }

    @Test
    fun theSuggestionPrefersAnActivityThatNeedsNoModelAndNeverInventsOne() {
        val weak = SkillInsights.summarise(skill(), listOf(obs(1, "a", false)))
        assertEquals(trainsClarity, SkillInsights.suggestedActivity(skill(), weak, listOf(needsModel, trainsClarity)))
        assertEquals(needsModel, SkillInsights.suggestedActivity(skill(), weak, listOf(unrelated, needsModel)))
        assertNull(SkillInsights.suggestedActivity(skill(), weak, listOf(unrelated)))
    }
}
