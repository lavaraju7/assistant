package com.assistant.domain.learning

import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Days with any practice in one 7-day stretch. [weekStart] is its first day. */
data class PracticeWeek(val weekStart: LocalDate, val practiceDays: Int)

/** How many suggestions were started in the last four weeks and how many of those were finished. */
data class RecommendationOutcomes(val started: Int, val finished: Int)

/**
 * The figures behind "How it is going" (PLAN.md U6f). They count what the user did on this
 * device; they are not measured skill and feed no level (Hard Rule 6).
 */
object HowItsGoing {

    const val WEEKS = 4
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** A suggestion counts as finished if its practice was done within this long of starting it. */
    const val FINISH_WITHIN_MS = DAY_MS

    /** The days with any practice: a finished or open conversation, or a recorded exercise. */
    fun practiceDates(sessions: List<Session>, attempts: List<ExerciseAttempt>, zone: ZoneId): Set<LocalDate> {
        val counted = sessions.filter { it.status != SessionStatus.CANCELLED && it.type != SessionType.PRACTICE }
        return (counted.map { it.endedAt ?: it.startedAt } + attempts.map { it.completedAt })
            .map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            .toSet()
    }

    /** The last [WEEKS] stretches of 7 days, oldest first, the last ending today. */
    fun practiceWeeks(
        sessions: List<Session>,
        attempts: List<ExerciseAttempt>,
        nowMs: Long,
        zone: ZoneId
    ): List<PracticeWeek> {
        val days = practiceDates(sessions, attempts, zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return (WEEKS - 1 downTo 0).map { back ->
            val start = today.minusDays(6L + 7L * back)
            PracticeWeek(start, (0L until 7L).count { start.plusDays(it) in days })
        }
    }

    /**
     * Started suggestions in the last four weeks, and how many were then done: a drill by an
     * attempt at its exercise, a conversation by a chat that began, within [FINISH_WITHIN_MS].
     */
    fun outcomes(
        choices: List<RecommendationChoice>,
        activities: List<PracticeActivity>,
        attempts: List<ExerciseAttempt>,
        sessions: List<Session>,
        nowMs: Long,
        withinDays: Int = WEEKS * 7
    ): RecommendationOutcomes {
        val since = nowMs - withinDays * DAY_MS
        val byId = activities.associateBy { it.id }
        val started = choices.filter { it.kind == ChoiceKind.STARTED && it.at > since }
        val finished = started.count { choice ->
            val activity = byId[choice.activityId] ?: return@count false
            val window = choice.at..(choice.at + FINISH_WITHIN_MS)
            when (activity.type) {
                ActivityType.DRILL -> attempts.any { it.exerciseId == activity.exerciseId && it.completedAt in window }
                ActivityType.CONVERSATION -> sessions.any {
                    it.type == SessionType.CHAT && it.status != SessionStatus.CANCELLED && it.startedAt in window
                }
            }
        }
        return RecommendationOutcomes(started.size, finished)
    }
}
