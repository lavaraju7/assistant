package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HowItsGoingTest {

    private val day = 24L * 60 * 60 * 1000
    private val zone = ZoneOffset.UTC
    private val now = 100 * day + 10 * 60 * 60 * 1000L

    private fun attemptOn(daysAgo: Int, exercise: String = "explain_60s") =
        ExerciseAttempt("a-$daysAgo-$exercise", exercise, completedAt = now - daysAgo * day)

    private fun chat(daysAgo: Int, status: SessionStatus = SessionStatus.COMPLETED) =
        Session("c-$daysAgo", SessionType.CHAT, "chat", startedAt = now - daysAgo * day, endedAt = now - daysAgo * day + 600_000, status = status)

    @Test
    fun fourWeeksAreReturnedOldestFirstTheLastEndingToday() {
        val weeks = HowItsGoing.practiceWeeks(emptyList(), emptyList(), now, zone)
        assertEquals(4, weeks.size)
        assertEquals(LocalDate.ofEpochDay(100).minusDays(27), weeks.first().weekStart)
        assertEquals(LocalDate.ofEpochDay(100).minusDays(6), weeks.last().weekStart)
        assertEquals(listOf(0, 0, 0, 0), weeks.map { it.practiceDays })
    }

    @Test
    fun practiceDaysCountEachDayOnceWhateverWasDone() {
        val attempts = listOf(attemptOn(0), attemptOn(0, "star_story"), attemptOn(2), attemptOn(8), attemptOn(9), attemptOn(30))
        val weeks = HowItsGoing.practiceWeeks(listOf(chat(2), chat(15)), attempts, now, zone)
        // Days ago: this week 0 and 2; last week 8 and 9; two weeks ago 15; the one 30 days ago is out of range.
        assertEquals(listOf(0, 1, 2, 2), weeks.map { it.practiceDays })
    }

    @Test
    fun aCancelledChatIsNotPractice() {
        val weeks = HowItsGoing.practiceWeeks(listOf(chat(1, SessionStatus.CANCELLED)), emptyList(), now, zone)
        assertEquals(0, weeks.sumOf { it.practiceDays })
    }

    private val drill = PracticeActivityCatalog.ALL.first { it.id == "drill:no_fillers" }
    private val conversation = PracticeActivityCatalog.ALL.first { it.type == com.assistant.domain.practice.ActivityType.CONVERSATION }

    private fun started(activityId: String, at: Long) = RecommendationChoice("s-$activityId-$at", activityId, ChoiceKind.STARTED, at)

    @Test
    fun aStartedDrillIsFinishedWhenItsAttemptFollowsWithinADay() {
        val at = now - 3 * day
        val choices = listOf(started(drill.id, at))
        val done = ExerciseAttempt("a", drill.exerciseId!!, completedAt = at + 30 * 60_000)
        assertEquals(RecommendationOutcomes(1, 1), HowItsGoing.outcomes(choices, PracticeActivityCatalog.ALL, listOf(done), emptyList(), now))
    }

    @Test
    fun anAttemptAfterADayOrAtAnotherExerciseDoesNotFinishIt() {
        val at = now - 3 * day
        val choices = listOf(started(drill.id, at))
        val late = ExerciseAttempt("a", drill.exerciseId!!, completedAt = at + day + 1)
        val other = ExerciseAttempt("b", "star_story", completedAt = at + 60_000)
        val earlier = ExerciseAttempt("c", drill.exerciseId!!, completedAt = at - 60_000)
        assertEquals(RecommendationOutcomes(1, 0), HowItsGoing.outcomes(choices, PracticeActivityCatalog.ALL, listOf(late, other, earlier), emptyList(), now))
    }

    @Test
    fun aStartedConversationIsFinishedByAChatThatBegan() {
        val at = now - 2 * day
        val choices = listOf(started(conversation.id, at))
        val session = Session("c", SessionType.CHAT, "chat", startedAt = at + 60_000, endedAt = at + 600_000, status = SessionStatus.COMPLETED)
        assertEquals(RecommendationOutcomes(1, 1), HowItsGoing.outcomes(choices, PracticeActivityCatalog.ALL, emptyList(), listOf(session), now))
        val cancelled = session.copy(status = SessionStatus.CANCELLED)
        assertEquals(RecommendationOutcomes(1, 0), HowItsGoing.outcomes(choices, PracticeActivityCatalog.ALL, emptyList(), listOf(cancelled), now))
    }

    @Test
    fun onlyStartsInTheLastFourWeeksCountAndOtherChoicesAreIgnored() {
        val choices = listOf(
            started(drill.id, now - 40 * day),
            RecommendationChoice("n", drill.id, ChoiceKind.NOT_TODAY, now - day),
            started(drill.id, now - 5 * day)
        )
        assertEquals(RecommendationOutcomes(1, 0), HowItsGoing.outcomes(choices, PracticeActivityCatalog.ALL, emptyList(), emptyList(), now))
    }
}
