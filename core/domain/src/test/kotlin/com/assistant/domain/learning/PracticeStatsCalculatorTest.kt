package com.assistant.domain.learning

import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PracticeStatsCalculatorTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int = 10, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val now = at(10, 18)

    private fun attempt(day: Int, exercise: String = "explain_60s", hour: Int = 10) =
        ExerciseAttempt("a-$day-$hour-$exercise", exercise, completedAt = at(day, hour))

    private fun stats(sessions: List<Session> = emptyList(), attempts: List<ExerciseAttempt> = emptyList()) =
        PracticeStatsCalculator.stats(sessions, attempts, now, zone)

    @Test
    fun noPracticeMeansZeroEverything() {
        assertEquals(PracticeStats(0, 0, 0, 0), stats())
    }

    @Test
    fun consecutiveDaysEndingTodayMakeAStreak() {
        assertEquals(3, stats(attempts = listOf(attempt(8), attempt(9), attempt(10))).dayStreak)
    }

    @Test
    fun aStreakEndingYesterdayStillCountsBeforeTodaysPractice() {
        assertEquals(2, stats(attempts = listOf(attempt(8), attempt(9))).dayStreak)
    }

    @Test
    fun aMissedDayBreaksTheStreak() {
        assertEquals(1, stats(attempts = listOf(attempt(7), attempt(8), attempt(10))).dayStreak)
        assertEquals(0, stats(attempts = listOf(attempt(7), attempt(8))).dayStreak)
    }

    @Test
    fun severalSessionsOnOneDayCountAsOneStreakDay() {
        assertEquals(1, stats(attempts = listOf(attempt(10, hour = 8), attempt(10, hour = 9))).dayStreak)
    }

    @Test
    fun daysFollowTheLocalTimeZone() {
        // 23:30 local on the 9th counts as the 9th, so the streak runs 9th–10th.
        assertEquals(2, stats(attempts = listOf(ExerciseAttempt("late", "explain_60s", completedAt = at(9, 23, 30)), attempt(10))).dayStreak)
    }

    @Test
    fun practiceTimeAddsSessionLengthsAndDrillTargets() {
        val interview = Session("i", SessionType.INTERVIEW, "technical", startedAt = at(9, 10), endedAt = at(9, 10, 20))
        val openChat = Session("c", SessionType.CHAT, "free_chat", startedAt = at(9, 12))
        // explain_60s is 60 s, explain_120s is 120 s: 3 minutes of drills.
        val result = stats(listOf(interview, openChat), listOf(attempt(9, "explain_60s"), attempt(10, "explain_120s")))
        assertEquals(20 + 3, result.estimatedPracticeMinutes)
    }

    @Test
    fun aSessionLeftOpenIsCapped() {
        val leftOpen = Session("i", SessionType.INTERVIEW, "technical", startedAt = at(9, 8), endedAt = at(9, 20))
        assertEquals(PracticeStatsCalculator.MAX_SESSION_MINUTES, stats(listOf(leftOpen)).estimatedPracticeMinutes)
    }

    @Test
    fun practiceSessionsAreNotCountedTwiceAndCancelledOnesNotAtAll() {
        val practice = Session("practice-r1", SessionType.PRACTICE, "explain_60s", startedAt = at(10, 9), endedAt = at(10, 9, 1),
            status = SessionStatus.COMPLETED)
        val cancelled = Session("i", SessionType.INTERVIEW, "technical", startedAt = at(10, 11), status = SessionStatus.CANCELLED)
        val result = stats(listOf(practice, cancelled), listOf(attempt(10)))
        assertEquals(1, result.totalSessions)
        assertEquals(1, result.estimatedPracticeMinutes)
    }

    @Test
    fun thisWeekIsTheLastSevenLocalDays() {
        val result = stats(attempts = listOf(attempt(3), attempt(4), attempt(9), attempt(10)))
        assertEquals(3, result.sessionsThisWeek)
        assertEquals(4, result.totalSessions)
    }
}
