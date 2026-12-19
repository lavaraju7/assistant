package com.assistant.domain.learning

import com.assistant.domain.learning.adaptive.LearningPlan
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the user did with a recommendation or a plan item (PLAN.md U6). */
enum class ChoiceKind {
    /** "Not today" on Home: no suggestion for the rest of the day. */
    NOT_TODAY,

    /** "Something else" on Home: this one is set aside for today and the next best is offered. */
    SOMETHING_ELSE,

    /** Skipped today on Your plan. */
    SKIPPED_IN_PLAN,

    /** Moved from today to tomorrow on Your plan. */
    MOVED_TO_TOMORROW,

    /** The user started it from a recommendation or the plan. */
    STARTED
}

/**
 * One choice, kept on the device (decision 115). [reasonKey] is the kind of reason the
 * recommendation gave (see [RecommendationChoices.reasonKey]), so "why was this offered" is not
 * lost when the user answers it.
 */
data class RecommendationChoice(
    val id: String,
    val activityId: String,
    val kind: ChoiceKind,
    val at: Long,
    val reasonKey: String = ""
)

/** Stores the user's choices about recommendations and the plan. Local only. */
interface RecommendationChoiceRepository {
    fun observe(): kotlinx.coroutines.flow.Flow<List<RecommendationChoice>>
    suspend fun record(choice: RecommendationChoice)

    /** Takes a choice back, for "Undo". */
    suspend fun remove(id: String)
    suspend fun clearAll()
}

/** The rules over those choices. Pure; "today" is the user's calendar day in [ZoneId]. */
object RecommendationChoices {

    private val SET_ASIDE_TODAY = setOf(ChoiceKind.NOT_TODAY, ChoiceKind.SOMETHING_ELSE, ChoiceKind.SKIPPED_IN_PLAN, ChoiceKind.MOVED_TO_TOMORROW)

    fun reasonKey(reason: RecommendationReason): String = reason::class.simpleName.orEmpty()

    private fun dayOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    private fun today(choices: List<RecommendationChoice>, nowMs: Long, zone: ZoneId): List<RecommendationChoice> {
        val day = dayOf(nowMs, zone)
        return choices.filter { dayOf(it.at, zone) == day }
    }

    /** Activities not to offer again today, because the user set them aside or moved them. */
    fun setAsideToday(choices: List<RecommendationChoice>, nowMs: Long, zone: ZoneId): Set<String> =
        today(choices, nowMs, zone).filter { it.kind in SET_ASIDE_TODAY }.map { it.activityId }.toSet()

    /** True when the user said "Not today": Home offers no suggestion until tomorrow. */
    fun isRestDay(choices: List<RecommendationChoice>, nowMs: Long, zone: ZoneId): Boolean =
        today(choices, nowMs, zone).any { it.kind == ChoiceKind.NOT_TODAY }

    /** The activities the user moved to tomorrow today. */
    fun movedToTomorrow(choices: List<RecommendationChoice>, nowMs: Long, zone: ZoneId): List<String> =
        today(choices, nowMs, zone).filter { it.kind == ChoiceKind.MOVED_TO_TOMORROW }.map { it.activityId }.distinct()

    /**
     * Today's plan with the user's choices applied: what was skipped, moved or set aside leaves
     * today, and what was moved is first on tomorrow's list (once). The plan is not stored, so
     * this runs each time it is shown.
     */
    fun applyToPlan(plan: LearningPlan, choices: List<RecommendationChoice>, nowMs: Long, zone: ZoneId): LearningPlan {
        val away = setAsideToday(choices, nowMs, zone)
        if (away.isEmpty() || plan.days.isEmpty()) return plan
        val first = plan.days.first()
        val moved = movedToTomorrow(choices, nowMs, zone)
        val movedItems = first.items.filter { it.activity.id in moved }
        val days = plan.days.mapIndexed { index, day ->
            when (index) {
                0 -> day.copy(items = day.items.filter { it.activity.id !in away })
                1 -> {
                    val already = day.items.map { it.activity.id }.toSet()
                    day.copy(items = movedItems.filter { it.activity.id !in already }.map { it.copy(done = false) } + day.items)
                }
                else -> day
            }
        }
        return plan.copy(days = days)
    }
}
