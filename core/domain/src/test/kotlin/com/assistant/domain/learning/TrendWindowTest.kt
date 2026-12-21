package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendWindowTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun obs(skill: String, session: String, at: Long) =
        SkillObservation(id = "$skill-$session-$at", skillId = skill, sessionId = session, score = 3.0, timestamp = at, evidence = "")

    private val skills = listOf(
        Skill(id = "clarity", category = SkillCategory.COMMUNICATION, name = "Clarity"),
        Skill(id = "grammar", category = SkillCategory.COMMUNICATION, name = "Grammar")
    )

    @Test
    fun allTimeHasNoStart() = assertNull(TrendWindow.since(now, null))

    @Test
    fun aWeekStartsSevenDaysBack() = assertEquals(93 * day, TrendWindow.since(now, 7))

    @Test
    fun withinKeepsItemsFromTheStartOnAndTheirOrder() {
        val times = listOf(80 * day, 93 * day, 95 * day, 99 * day)
        assertEquals(listOf(93 * day, 95 * day, 99 * day), TrendWindow.within(times, 93 * day) { it })
        assertEquals(times, TrendWindow.within(times, null) { it })
    }

    @Test
    fun reviewedSessionsAreCountedPerAreaInsideThePeriodOnly() {
        val observations = listOf(
            obs("clarity", "s1", 50 * day), // outside a 30-day period
            obs("clarity", "s2", 80 * day),
            obs("clarity", "s2", 80 * day + 1), // same session counts once
            obs("clarity", "s3", 98 * day),
            obs("grammar", "s3", 98 * day)
        )
        val month = TrendWindow.reviewedSessionsByArea(skills, observations, TrendWindow.since(now, 30))
        assertEquals(2, month[FocusArea.CLARITY_STRUCTURE])
        assertEquals(1, month[FocusArea.LANGUAGE])
        assertEquals(0, month[FocusArea.STORYTELLING])
        val all = TrendWindow.reviewedSessionsByArea(skills, observations, null)
        assertEquals(3, all[FocusArea.CLARITY_STRUCTURE])
    }

    @Test(expected = IllegalArgumentException::class)
    fun aPeriodOfNoDaysIsRefused() {
        TrendWindow.since(now, 0)
    }
}
