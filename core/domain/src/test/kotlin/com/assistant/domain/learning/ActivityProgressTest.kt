package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityProgressTest {

    private val day = ReviewCard.DAY_MS
    private val now = 100 * day
    private val drill = PracticeActivityCatalog.byId("drill:explain_60s")!!
    private val other = PracticeActivityCatalog.byId("drill:no_fillers")!!
    private val conversation = PracticeActivityCatalog.byId("conversation")!!

    private fun attempt(exercise: String, at: Long) = ExerciseAttempt("a$at$exercise", exercise, completedAt = at)
    private fun card(skill: String, due: Long) = ReviewCard("c$skill$due", skill, nextReviewDue = due)

    private fun status(
        activity: com.assistant.domain.practice.PracticeActivity = drill,
        attempts: List<ExerciseAttempt> = emptyList(),
        cards: List<ReviewCard> = emptyList(),
        sessions: List<Session> = emptyList()
    ) = ActivityProgressRules.of(activity, attempts, cards, sessions, now)

    @Test
    fun anActivityNeverDoneIsNew() {
        val p = status(attempts = listOf(attempt(other.exerciseId!!, now - day)))
        assertEquals(ActivityStatus.NEW, p.status)
        assertNull(p.lastPractisedAtMs)
        assertNull(p.daysSince(now))
    }

    @Test
    fun anActivityDoneWithNothingDueIsDoneAndRemembersTheLatestTime() {
        val p = status(attempts = listOf(attempt(drill.exerciseId!!, now - 5 * day), attempt(drill.exerciseId!!, now - 2 * day)))
        assertEquals(ActivityStatus.DONE, p.status)
        assertEquals(now - 2 * day, p.lastPractisedAtMs)
        assertEquals(2, p.daysSince(now))
    }

    @Test
    fun aDueCardForOneOfItsSkillsMakesItDueForRevision() {
        val skill = drill.targetSkills.first()
        val p = status(attempts = listOf(attempt(drill.exerciseId!!, now - 3 * day)), cards = listOf(card(skill, now - 1)))
        assertEquals(ActivityStatus.DUE_FOR_REVISION, p.status)
    }

    @Test
    fun aCardNotYetDueOrForAnotherSkillDoesNotCount() {
        val attempts = listOf(attempt(drill.exerciseId!!, now - 3 * day))
        assertEquals(ActivityStatus.DONE, status(attempts = attempts, cards = listOf(card(drill.targetSkills.first(), now + day))).status)
        assertEquals(ActivityStatus.DONE, status(attempts = attempts, cards = listOf(card("some_other_skill", now - day))).status)
    }

    @Test
    fun aDueCardOnAnActivityNeverDoneStaysNew() {
        assertEquals(ActivityStatus.NEW, status(cards = listOf(card(drill.targetSkills.first(), now - day))).status)
    }

    @Test
    fun theConversationCountsChatSessionsOnly() {
        val chat = Session(id = "s1", type = SessionType.CHAT, mode = "chat", startedAt = now - 4 * day, endedAt = now - 3 * day)
        val practice = Session(id = "s2", type = SessionType.PRACTICE, mode = "x", startedAt = now - day)
        assertEquals(ActivityStatus.NEW, status(conversation, sessions = listOf(practice)).status)
        val p = status(conversation, sessions = listOf(chat, practice))
        assertEquals(ActivityStatus.DONE, p.status)
        assertEquals(3, p.daysSince(now))
    }

    @Test
    fun aTimeInTheFutureIsNeverNegativeDays() {
        assertEquals(0, ActivityProgress(ActivityStatus.DONE, now + day).daysSince(now))
    }
}
