package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Practice activity figures for Home and Progress (M10 Task 9a, decision 29). These count what
 * the user did; they are not measured skill and never feed a level.
 *
 * @property dayStreak consecutive local days with any practice, ending today, or ending yesterday
 *   if nothing has been done yet today.
 * @property estimatedPracticeMinutes an estimate, always shown as "about": session start-to-end
 *   times where an end exists, plus drills at their exercise's target length. Chats without an
 *   end time add nothing.
 * @property sessionsThisWeek practice done in the last 7 local days, including today.
 */
data class PracticeStats(
    val dayStreak: Int,
    val estimatedPracticeMinutes: Int,
    val sessionsThisWeek: Int,
    val totalSessions: Int
)

object PracticeStatsCalculator {

    /** Sessions longer than this are capped: an app left open is not practice. */
    const val MAX_SESSION_MINUTES = 90

    fun stats(
        sessions: List<Session>,
        attempts: List<ExerciseAttempt>,
        nowMs: Long,
        zone: ZoneId
    ): PracticeStats {
        val counted = sessions.filter { it.status != SessionStatus.CANCELLED && it.type != SessionType.PRACTICE }
        // A drill is one attempt; its PRACTICE session would count it twice.
        val activityTimes = counted.map { it.endedAt ?: it.startedAt } + attempts.map { it.completedAt }

        val today = day(nowMs, zone)
        val practisedDays = activityTimes.map { day(it, zone) }.toSet()
        var streakEnd = if (today in practisedDays) today else today.minusDays(1)
        var streak = 0
        while (streakEnd in practisedDays) {
            streak++
            streakEnd = streakEnd.minusDays(1)
        }

        val weekStart = today.minusDays(6)
        val thisWeek = activityTimes.count { !day(it, zone).isBefore(weekStart) && !day(it, zone).isAfter(today) }

        val sessionMinutes = counted.sumOf { session ->
            val end = session.endedAt ?: return@sumOf 0
            ((end - session.startedAt).coerceAtLeast(0L) / 60_000L).toInt().coerceAtMost(MAX_SESSION_MINUTES)
        }
        val drillLength = PracticeExercise.BUILT_IN_EXERCISES.associate { it.id to (it.targetDurationSec ?: 60) }
        val drillSeconds = attempts.sumOf { drillLength[it.exerciseId] ?: 60 }

        return PracticeStats(
            dayStreak = streak,
            estimatedPracticeMinutes = sessionMinutes + (drillSeconds + 59) / 60,
            sessionsThisWeek = thisWeek,
            totalSessions = activityTimes.size
        )
    }

    private fun day(epochMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
}
