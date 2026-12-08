package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.ActivityRanker
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One planned activity; [done] only for today, from practice actually recorded today. */
data class PlannedItem(val activity: PracticeActivity, val reason: RecommendationReason, val done: Boolean = false)

data class PlanDay(val date: LocalDate, val items: List<PlannedItem>) {
    val plannedMinutes: Int get() = items.sumOf { it.activity.estimatedMinutes }
}

data class LearningPlan(val days: List<PlanDay>)

/**
 * The 7-day plan (P2.4 Task 9, decision 61, SPEC AL7). Built with [ActivityRanker] day by day:
 * each day takes activities until the daily budget (the enabled tracks' preferred minutes added
 * up) is used, and each pick counts as practised for the rest of the plan, so days vary and the
 * tracks share the week by their priority weights. A due review answered by a pick is not
 * planned again within the week.
 *
 * Not stored: it is rebuilt from history each time. Selection uses history up to the start of
 * today, so doing today's items does not reshuffle today; [PlannedItem.done] marks them.
 * Deterministic for the same input, date and [zone]. No LLM.
 */
object LearningPlanner {
    const val DAYS = 7
    private const val PLAN_HOUR = 9L

    fun plan(input: RankingInput, zone: ZoneId): LearningPlan {
        val today = Instant.ofEpochMilli(input.nowMs).atZone(zone).toLocalDate()
        val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val budget = input.preferences.tracks.filter { it.enabled }.sumOf { it.preferredMinutes }

        var attempts = input.exerciseAttempts.filter { it.completedAt < todayStart }
        var sessions = input.sessions.filter { it.startedAt < todayStart }
        var cards = input.reviewCards

        val days = (0 until DAYS).map { offset ->
            val date = today.plusDays(offset.toLong())
            val at = date.atStartOfDay(zone).plusHours(PLAN_HOUR).toInstant().toEpochMilli()
            val items = mutableListOf<PlannedItem>()
            var remaining = budget
            while (true) {
                val picked = items.map { it.activity.id }.toSet()
                val candidates = input.activities.filter { it.id !in picked }
                    .filter { items.isEmpty() || it.estimatedMinutes <= remaining }
                if (candidates.isEmpty()) break
                val result = ActivityRanker.recommend(
                    input.copy(activities = candidates, exerciseAttempts = attempts, sessions = sessions, reviewCards = cards, nowMs = at)
                )
                val rec = (result as? RecommendationResult.Recommended)?.recommendation ?: break
                items += PlannedItem(rec.activity, rec.reason)
                remaining -= rec.activity.estimatedMinutes
                attempts = attempts + practisedAttempt(rec.activity, at)
                sessions = sessions + listOfNotNull(practisedSession(rec.activity, at))
                (rec.reason as? RecommendationReason.ReviewDue)?.let { due ->
                    val after = at + (DAYS + 1) * ReviewCard.DAY_MS
                    cards = cards.map { if (it.skillId == due.skillId) it.copy(nextReviewDue = after) else it }
                }
                if (remaining <= 0) break
            }
            PlanDay(date, items)
        }

        val todayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val doneToday = practisedBetween(input, todayStart, todayEnd)
        val first = days.first().let { day -> day.copy(items = day.items.map { it.copy(done = it.activity.id in doneToday) }) }
        return LearningPlan(listOf(first) + days.drop(1))
    }

    /** Ids of activities with practice recorded in [fromMs, toMs). */
    private fun practisedBetween(input: RankingInput, fromMs: Long, toMs: Long): Set<String> {
        val exercises = input.exerciseAttempts.filter { it.completedAt in fromMs until toMs }.map { it.exerciseId }.toSet()
        val todaySessions = input.sessions.filter { it.startedAt in fromMs until toMs && it.status != SessionStatus.CANCELLED }
        return input.activities.filter { activity ->
            when (activity.type) {
                ActivityType.DRILL -> activity.exerciseId in exercises
                ActivityType.CONVERSATION -> todaySessions.any { it.type == SessionType.CHAT }
                ActivityType.INTERVIEW -> todaySessions.any {
                    it.type == SessionType.INTERVIEW && it.mode.equals(activity.interviewMode?.name, ignoreCase = true)
                }
            }
        }.map { it.id }.toSet()
    }

    private fun practisedAttempt(activity: PracticeActivity, at: Long): List<ExerciseAttempt> =
        if (activity.type == ActivityType.DRILL && activity.exerciseId != null) {
            listOf(ExerciseAttempt(id = "plan:${activity.id}:$at", exerciseId = activity.exerciseId, completedAt = at))
        } else {
            emptyList()
        }

    private fun practisedSession(activity: PracticeActivity, at: Long): Session? = when (activity.type) {
        ActivityType.DRILL -> null
        ActivityType.CONVERSATION -> Session(id = "plan:${activity.id}:$at", type = SessionType.CHAT, mode = "chat", startedAt = at, endedAt = at, status = SessionStatus.COMPLETED)
        ActivityType.INTERVIEW -> Session(
            id = "plan:${activity.id}:$at", type = SessionType.INTERVIEW,
            mode = activity.interviewMode?.name?.lowercase().orEmpty(), startedAt = at, endedAt = at, status = SessionStatus.COMPLETED
        )
    }
}
