package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * The engagement the owner accepted (PLAN.md X6): the person can see that practising works, never
 * pressure to come back. Counts of stored data only; no streaks, points or claims about the person.
 */
data class WeeklySummary(val practiceDays: Int, val started: Int, val finished: Int)

object WeeklySummaries {

    /** The Monday of the week [nowMs] is in; a summary is offered once per such week. */
    fun weekKey(nowMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()

    /**
     * The last seven days, or null when nothing was practised before today in them: there is
     * nothing to sum up, and a quiet week is never turned into a reminder.
     */
    fun of(
        sessions: List<Session>,
        attempts: List<ExerciseAttempt>,
        choices: List<RecommendationChoice>,
        activities: List<PracticeActivity>,
        nowMs: Long,
        zone: ZoneId
    ): WeeklySummary? {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val days = HowItsGoing.practiceDates(sessions, attempts, zone)
            .filter { it >= today.minusDays(6) && it <= today }
        if (days.none { it < today }) return null
        val outcomes = HowItsGoing.outcomes(choices, activities, attempts, sessions, nowMs, withinDays = 7)
        return WeeklySummary(days.size, outcomes.started, outcomes.finished)
    }
}

enum class Milestone {
    FIRST_RECORDING,
    FIRST_BASELINE,
    FIRST_REPEAT,
    FOUR_DAYS_IN_MONTH,
    TWELVE_DAYS_IN_MONTH,
    WEAKNESS_MASTERED
}

/** [date] is null where the stored data does not say when it happened. */
data class ReachedMilestone(val milestone: Milestone, val date: LocalDate?)

object Milestones {

    fun reached(
        sessions: List<Session>,
        attempts: List<ExerciseAttempt>,
        baselineCompletedAt: Long?,
        masteredCount: Int,
        zone: ZoneId
    ): List<ReachedMilestone> {
        fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val ordered = attempts.sortedBy { it.completedAt }
        val seen = mutableSetOf<String>()
        val firstRepeat = ordered.firstOrNull { !seen.add(it.exerciseId) }
        val months = HowItsGoing.practiceDates(sessions, attempts, zone).sorted().groupBy { YearMonth.from(it) }.values
        fun nthDayOfAMonth(n: Int) = months.firstOrNull { it.size >= n }?.get(n - 1)

        return buildList {
            ordered.firstOrNull()?.let { add(ReachedMilestone(Milestone.FIRST_RECORDING, date(it.completedAt))) }
            baselineCompletedAt?.let { add(ReachedMilestone(Milestone.FIRST_BASELINE, date(it))) }
            firstRepeat?.let { add(ReachedMilestone(Milestone.FIRST_REPEAT, date(it.completedAt))) }
            nthDayOfAMonth(4)?.let { add(ReachedMilestone(Milestone.FOUR_DAYS_IN_MONTH, it)) }
            nthDayOfAMonth(12)?.let { add(ReachedMilestone(Milestone.TWELVE_DAYS_IN_MONTH, it)) }
            if (masteredCount > 0) add(ReachedMilestone(Milestone.WEAKNESS_MASTERED, null))
        }
    }
}
