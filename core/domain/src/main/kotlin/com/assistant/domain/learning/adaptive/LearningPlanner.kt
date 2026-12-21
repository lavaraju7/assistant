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

    /** Every planned item was practised: Home's "done for today" state (DESIGN-SPEC.md 6.1, state C). An empty day is never complete. */
    val isComplete: Boolean get() = items.isNotEmpty() && items.all { it.done }

    /** How many of the day's items were practised; only today's can be, since later days have not happened. */
    val doneCount: Int get() = items.count { it.done }

    /** The last item practised today, or null when none is done yet. */
    val lastDone: PlannedItem? get() = items.lastOrNull { it.done }
}

/**
 * [reviewsWaiting] is how many reviews are due but not planned for today: at most
 * [LearningPlanner.MAX_REVIEWS_PER_DAY] reviews go into a day, the rest wait and are shown as a count.
 */
data class LearningPlan(val days: List<PlanDay>, val reviewsWaiting: Int = 0)

/**
 * The 7-day plan (P2.4 Task 9, decision 61, SPEC AL7). Built with [ActivityRanker] day by day:
 * each day takes activities until the daily budget (the enabled areas' preferred minutes,
 * averaged by their priority weights) is used, and each pick counts as practised for the rest of
 * the plan, so days vary and the areas share the week by their priority weights. A due review answered by a pick is not
 * planned again within the week.
 *
 * Not stored: it is rebuilt from history each time. Selection uses history up to the start of
 * today, so doing today's items does not reshuffle today; [PlannedItem.done] marks them.
 * Deterministic for the same input, date and [zone]. No LLM.
 */
object LearningPlanner {
    const val DAYS = 7

    /** Most reviews planned in one day, so a long gap never becomes a long list (PLAN.md U6d). */
    const val MAX_REVIEWS_PER_DAY = 2
    private const val PLAN_HOUR = 9L

    /** Minutes a day: the enabled areas' preferred minutes, averaged by their shares of the split. */
    fun dailyBudget(preferences: com.assistant.domain.learning.LearningPreferences): Int {
        val enabled = preferences.areas.filter { it.enabled }
        if (enabled.isEmpty()) return 0
        return Math.round(enabled.sumOf { it.weightPercent * it.preferredMinutes } / enabled.sumOf { it.weightPercent }.toDouble()).toInt()
    }

    /**
     * @param todayMinutes the time the user has today (P3.4, WP5); replaces the daily budget for
     *   today only. Null keeps the usual budget.
     */
    fun plan(input: RankingInput, zone: ZoneId, todayMinutes: Int? = null): LearningPlan {
        val today = Instant.ofEpochMilli(input.nowMs).atZone(zone).toLocalDate()
        val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val budget = dailyBudget(input.preferences)

        var attempts = input.exerciseAttempts.filter { it.completedAt < todayStart }
        var sessions = input.sessions.filter { it.startedAt < todayStart }
        var cards = input.reviewCards

        val days = (0 until DAYS).map { offset ->
            val date = today.plusDays(offset.toLong())
            val at = date.atStartOfDay(zone).plusHours(PLAN_HOUR).toInstant().toEpochMilli()
            val items = mutableListOf<PlannedItem>()
            var remaining = if (offset == 0 && todayMinutes != null) todayMinutes else budget
            // At most one drill per open plan item a day, so three items cannot crowd out reviews (WP4).
            var focus = input.planFocus
            while (true) {
                val picked = items.map { it.activity.id }.toSet()
                val candidates = input.activities.filter { it.id !in picked }
                    .filter { items.isEmpty() || it.estimatedMinutes <= remaining }
                if (candidates.isEmpty()) break
                // Past the day's review limit the rest of the day is planned without due reviews.
                val reviewsToday = items.count { it.reason is RecommendationReason.ReviewDue }
                val cardsForPick = if (reviewsToday >= MAX_REVIEWS_PER_DAY) emptyList() else cards
                val result = ActivityRanker.recommend(
                    input.copy(activities = candidates, exerciseAttempts = attempts, sessions = sessions, reviewCards = cardsForPick, nowMs = at, planFocus = focus)
                )
                val rec = (result as? RecommendationResult.Recommended)?.recommendation ?: break
                items += PlannedItem(rec.activity, rec.reason)
                (rec.reason as? RecommendationReason.PlanItem)?.let { used -> focus = focus.filter { it.itemKey != used.itemKey } }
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
        val dismissed = input.skills.filter { it.isDismissed }.map { it.id }.toSet()
        val trained = input.activities.flatMap { it.targetSkills }.toSet()
        val dueSkills = input.reviewCards
            .filter { it.nextReviewDue <= input.nowMs && it.skillId !in dismissed && it.skillId in trained }
            .map { it.skillId }.toSet()
        val plannedToday = first.items.mapNotNull { (it.reason as? RecommendationReason.ReviewDue)?.skillId }.toSet()
        return LearningPlan(listOf(first) + days.drop(1), reviewsWaiting = (dueSkills - plannedToday).size)
    }

    /**
     * What was planned for yesterday and not done (P3.4, WP5): the plan rebuilt as of yesterday,
     * from history up to then. An approximation: the models, priorities and plan items are today's.
     */
    fun skippedYesterday(input: RankingInput, zone: ZoneId): List<PracticeActivity> {
        val yesterdayNoon = Instant.ofEpochMilli(input.nowMs).atZone(zone).toLocalDate().minusDays(1)
            .atStartOfDay(zone).plusHours(12).toInstant().toEpochMilli()
        return plan(input.copy(nowMs = yesterdayNoon), zone).days.first().items.filter { !it.done }.map { it.activity }
    }

    /** Ids of activities with practice recorded in [fromMs, toMs). */
    private fun practisedBetween(input: RankingInput, fromMs: Long, toMs: Long): Set<String> {
        val exercises = input.exerciseAttempts.filter { it.completedAt in fromMs until toMs }.map { it.exerciseId }.toSet()
        val todaySessions = input.sessions.filter { it.startedAt in fromMs until toMs && it.status != SessionStatus.CANCELLED }
        return input.activities.filter { activity ->
            when (activity.type) {
                ActivityType.DRILL -> activity.exerciseId in exercises
                ActivityType.CONVERSATION -> todaySessions.any { it.type == SessionType.CHAT }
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
    }
}
