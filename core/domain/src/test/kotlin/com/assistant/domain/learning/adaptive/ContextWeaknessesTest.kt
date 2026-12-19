package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextWeaknessesTest {

    private val skill = Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = 3.0, isProvisional = false, observationCount = 6, sessionCount = 4)
    private val sessions = listOf(
        Session("chat1", SessionType.CHAT, "chat"),
        Session("chat2", SessionType.CHAT, "chat"),
        Session("int1", SessionType.PRACTICE, "explain_60s"),
        Session("int2", SessionType.PRACTICE, "explain_60s")
    ).associateBy { it.id }

    private var n = 0
    private fun obs(session: String, score: Double, skillId: String = "clarity") =
        SkillObservation("o${n++}", skillId, session, score, timestamp = n.toLong(), evidence = "")

    private fun find(observations: List<SkillObservation>, skills: List<Skill> = listOf(skill)) =
        ContextWeaknesses.find(skills, observations, ObservationContext.resolve(observations, sessions))

    @Test
    fun aSkillClearlyWeakerInOneDrillIsFoundWithItsCounts() {
        val observations = listOf(obs("chat1", 4.0), obs("chat1", 4.0), obs("chat2", 4.0), obs("int1", 2.0), obs("int1", 2.0), obs("int2", 3.0))
        val weak = find(observations).single()
        assertEquals("PRACTICE:explain_60s", weak.context.key)
        assertEquals(7.0 / 3, weak.contextMean, 1e-9)
        assertEquals(4.0, weak.elsewhereMean, 1e-9)
        assertEquals(3, weak.contextObservations)
        assertEquals(2, weak.contextSessions)
        // The weak spot points the ranker at the matching activity.
        assertEquals(PracticeActivityCatalog.byId("drill:explain_60s")!!.contextKey, weak.context.key)
    }

    @Test
    fun oneBadSessionNeverQualifies() {
        val observations = listOf(obs("chat1", 4.0), obs("chat2", 4.0), obs("chat2", 4.0), obs("int1", 1.0), obs("int1", 1.0), obs("int1", 1.0))
        assertTrue(find(observations).isEmpty())
    }

    @Test
    fun aSmallGapOrAnAcceptableMeanIsNotAWeakSpot() {
        val smallGap = listOf(obs("chat1", 3.5), obs("chat1", 3.5), obs("chat2", 3.5), obs("int1", 3.0), obs("int1", 3.0), obs("int2", 3.0))
        assertTrue(find(smallGap).isEmpty())
        val fineHere = listOf(obs("chat1", 5.0), obs("chat1", 5.0), obs("chat2", 5.0), obs("int1", 3.5), obs("int1", 3.5), obs("int2", 3.5))
        assertTrue(find(fineHere).isEmpty())
    }

    @Test
    fun provisionalAndSpeechSkillsAreLeftOut() {
        val observations = listOf(obs("chat1", 4.0), obs("chat1", 4.0), obs("chat2", 4.0), obs("int1", 2.0), obs("int1", 2.0), obs("int2", 2.0))
        assertTrue(find(observations, listOf(skill.copy(isProvisional = true))).isEmpty())
        assertTrue(find(observations, listOf(skill.copy(category = SkillCategory.SPEECH))).isEmpty())
    }

    @Test
    fun observationsFromUnknownSessionsAreIgnored() {
        val observations = listOf(obs("chat1", 4.0), obs("chat1", 4.0), obs("chat2", 4.0), obs("gone", 1.0), obs("gone", 1.0), obs("gone", 1.0))
        assertTrue(find(observations).isEmpty())
    }

    @Test
    fun contextKeysMatchActivities() {
        assertEquals("CHAT", PracticeActivityCatalog.byId("conversation")!!.contextKey)
        assertEquals("PRACTICE:explain_60s", PracticeActivityCatalog.byId("drill:explain_60s")!!.contextKey)
        assertEquals("PRACTICE:explain_60s", ObservationContext.of(Session("p", SessionType.PRACTICE, "explain_60s")).key)
        // Old interview sessions have no activity, so they group under their type alone.
        assertEquals("INTERVIEW", ObservationContext.of(Session("i", SessionType.INTERVIEW, "technical")).key)
    }

    @Test
    fun aDismissedSkillHasNoWeakSpots() {
        val observations = listOf(obs("chat1", 4.0), obs("chat1", 4.0), obs("chat2", 4.0), obs("int1", 2.0), obs("int1", 2.0), obs("int2", 3.0))
        assertEquals(1, find(observations).size)
        assertTrue(find(observations, listOf(skill.copy(isDismissed = true))).isEmpty())
    }
}
