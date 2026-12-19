package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressChangeTest {

    private val day = ReviewCard.DAY_MS
    private val now = 100 * day
    private val prefs = LearningPreferences.DEFAULT

    private fun obs(skill: String, session: String, score: Double, daysAgo: Int, n: Int = 0) =
        SkillObservation("$skill-$session-$daysAgo-$n", skill, session, score, now - daysAgo * day + n, "q")

    /** The skill as the intake would store it now: re-rated from all its observations. */
    private fun current(id: String, category: SkillCategory, observations: List<SkillObservation>) =
        LearningEngine.computeSkillStatus(id, category, id, observations.filter { it.skillId == id })

    private fun changes(skills: List<Skill>, observations: List<SkillObservation>) =
        ProgressChange.changes(prefs, skills, observations, now)

    @Test
    fun aRiseOfAtLeastAThirdOfABandBetweenEstablishedLevelsIsReported() {
        // Established 10 days ago at 2.0; three answers at 4.0 this week.
        val o = listOf(
            obs("clarity", "s1", 2.0, 10), obs("clarity", "s2", 2.0, 10, 1), obs("clarity", "s2", 2.0, 9),
            obs("clarity", "s3", 4.0, 3), obs("clarity", "s4", 4.0, 2), obs("clarity", "s4", 4.0, 1)
        )
        val result = changes(listOf(current("clarity", SkillCategory.COMMUNICATION, o)), o)

        val skillChange = result.bySkill.getValue("clarity")
        assertTrue("rose: $skillChange", skillChange >= ProgressChange.MIN_CHANGE)
        assertEquals(skillChange, result.byArea.getValue(FocusArea.CLARITY_STRUCTURE), 0.001)
        assertNull("no other area has data", result.byArea[FocusArea.STORYTELLING])
    }

    @Test
    fun aChangeBelowTheThresholdIsNotShown() {
        val o = listOf(
            obs("clarity", "s1", 3.0, 10), obs("clarity", "s2", 3.0, 10, 1), obs("clarity", "s2", 3.0, 9),
            obs("clarity", "s3", 3.2, 1)
        )
        val result = changes(listOf(current("clarity", SkillCategory.COMMUNICATION, o)), o)
        assertTrue(result.bySkill.isEmpty())
        assertTrue(result.byArea.isEmpty())
        assertNull(result.combined)
    }

    @Test
    fun noChangeWhenTheSkillWasProvisionalSevenDaysAgo() {
        // Only one answer before the cutoff: not established then, so no "then" level.
        val o = listOf(
            obs("clarity", "s1", 1.0, 10),
            obs("clarity", "s2", 5.0, 3), obs("clarity", "s3", 5.0, 2), obs("clarity", "s3", 5.0, 1)
        )
        val result = changes(listOf(current("clarity", SkillCategory.COMMUNICATION, o)), o)
        assertTrue(result.bySkill.isEmpty())
        assertTrue(result.byArea.isEmpty())
    }

    @Test
    fun aSingleNewAnswerNeverCreatesAChangeOnItsOwn() {
        // Established and flat before; one very different answer today.
        val before = listOf(
            obs("clarity", "s1", 3.0, 20), obs("clarity", "s2", 3.0, 15), obs("clarity", "s3", 3.0, 10)
        )
        val o = before + obs("clarity", "s4", 5.0, 0)
        val result = changes(listOf(current("clarity", SkillCategory.COMMUNICATION, o)), o)
        // On its own this answer moves the weighted level by about 0.68 band, but it is one session.
        assertTrue(result.bySkill.isEmpty())
        assertTrue(result.byArea.isEmpty())
        assertNull(result.combined)
    }

    @Test
    fun aRiseNeedsNewAnswersFromTwoSessions() {
        val before = listOf(
            obs("clarity", "s1", 3.0, 20), obs("clarity", "s2", 3.0, 15), obs("clarity", "s3", 3.0, 10)
        )
        val oneSession = before + obs("clarity", "s4", 5.0, 2) + obs("clarity", "s4", 5.0, 1, 1)
        assertTrue(changes(listOf(current("clarity", SkillCategory.COMMUNICATION, oneSession)), oneSession).bySkill.isEmpty())

        val twoSessions = before + obs("clarity", "s4", 5.0, 2) + obs("clarity", "s5", 5.0, 1)
        val result = changes(listOf(current("clarity", SkillCategory.COMMUNICATION, twoSessions)), twoSessions)
        assertTrue(result.bySkill.getValue("clarity") >= ProgressChange.MIN_CHANGE)
    }

    @Test
    fun skillsAsOfIgnoresLaterObservations() {
        val o = listOf(obs("storytelling", "s1", 2.0, 10), obs("storytelling", "s2", 5.0, 1))
        val skill = current("storytelling", SkillCategory.COMMUNICATION, o)
        val then = ProgressChange.skillsAsOf(listOf(skill), o, now - 7 * day).single()
        assertEquals(1, then.observationCount)
        assertTrue(then.isProvisional)
    }

    @Test
    fun recentImprovementsListsOnlyEstablishedImprovingSkillsInTheArea() {
        val improving = Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", 4.0, false, 6, 3, trend = SkillTrend.IMPROVING)
        val stable = improving.copy(id = "grammar", name = "Grammar", trend = SkillTrend.STABLE)
        val story = improving.copy(id = "storytelling", name = "Storytelling")
        val all = listOf(improving, stable, story)

        assertEquals(listOf("clarity", "storytelling"), ProgressChange.recentImprovements(all).map { it.id })
        assertEquals(listOf("clarity"), ProgressChange.recentImprovements(all, FocusArea.CLARITY_STRUCTURE).map { it.id })
    }
}
