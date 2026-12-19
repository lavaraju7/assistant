package com.assistant.domain.plan

import com.assistant.domain.learning.PlanFocus
import com.assistant.domain.profile.SpeakingTargets

enum class ItemKind { FILLERS, PACE, AI_SKILL }

/** Where an item stands (PLAN.md P3.4, WP3). */
enum class ItemStatus {
    /** Not at the target yet, or too little data to say. */
    IN_PROGRESS,

    /** The current value meets the target, but not yet on enough separate days or sessions. */
    REACHED,

    /** The target was met on separate days or sessions (WP3). Reopens by itself if values slip. */
    MASTERED
}

/** The values that count as meeting a target. */
data class TargetRange(val min: Double, val max: Double) {
    operator fun contains(value: Double): Boolean = value in min..max
    fun distance(value: Double): Double = when {
        value < min -> min - value
        value > max -> value - max
        else -> 0.0
    }
}

/**
 * One weakness from the latest baseline, with a target and where the user stands now (WP1).
 * Derived from stored recordings, skills and the baseline each time; never stored.
 *
 * @property baselineValue fillers per 100 words, words a minute, or the mean band of the AI-judged
 *   dimension, as the baseline report measured it.
 * @property current the median of the last three recordings since the baseline (measured), or the
 *   established skill level (AI-judged); null when there is too little data.
 * @property evidenceCount recordings (measured) or observations (AI-judged) since the baseline.
 */
data class WeaknessItem(
    val key: String,
    val kind: ItemKind,
    val dimensionKey: String?,
    val baselineValue: Double,
    val target: TargetRange,
    val current: Double?,
    val evidenceCount: Int,
    val status: ItemStatus
) {
    /** Measured items come from recordings; AI-judged ones are an opinion and are labelled so (Hard Rule 5). */
    val measured: Boolean get() = kind != ItemKind.AI_SKILL

    /** The skill ids an activity must train to address this item. */
    val targetSkills: Set<String>
        get() = when (kind) {
            ItemKind.FILLERS -> setOf(WeaknessTargets.FILLER_SKILL)
            ItemKind.PACE -> setOf(WeaknessTargets.PACE_SKILL)
            ItemKind.AI_SKILL -> setOfNotNull(dimensionKey)
        }

    /** 0 when the target is met, 1 with no progress or no data, as a share of the baseline's distance. */
    val gap: Double
        get() {
            val now = current ?: return 1.0
            val start = target.distance(baselineValue)
            return if (start <= 0.0) 0.0 else (target.distance(now) / start).coerceIn(0.0, 1.0)
        }

    fun toFocus(): PlanFocus = PlanFocus(key, targetSkills, gap, measured)
}

/**
 * The user's weakness plan: at most [WeaknessTargets.MAX_OPEN] open items, the rest waiting, and
 * the mastered ones kept visible (WP1, WP3).
 */
data class WeaknessPlan(
    val baselineCompletedAt: Long,
    val open: List<WeaknessItem>,
    val waiting: Int,
    val mastered: List<WeaknessItem>
) {
    val all: List<WeaknessItem> get() = open + mastered

    /** The weekly review is offered from [WeaknessTargets.REVIEW_AFTER_DAYS] days after the baseline (WP7). */
    fun reviewDue(nowMs: Long): Boolean = nowMs >= baselineCompletedAt + WeaknessTargets.REVIEW_AFTER_DAYS * DAY_MS

    /** What the ranker is told about the open items (WP4). */
    fun focus(): List<PlanFocus> = open.map { it.toFocus() }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/**
 * Targets and counts for the plan (PLAN.md P3.4, WP2, WP3). First guesses in one tested place, like
 * the baseline's limits (decision 93), shown with their numbers.
 */
object WeaknessTargets {
    const val FILLER_SKILL = "filler_rate"
    const val PACE_SKILL = "pace_wpm"

    /** Default fillers per 100 words (the baseline limit is 5); the user's own is [SpeakingTargets]. */
    val FILLERS = fillersOf(SpeakingTargets.DEFAULT)

    /** Default words a minute (the baseline limits are 105 and 170); the user's own is [SpeakingTargets]. */
    val PACE = paceOf(SpeakingTargets.DEFAULT)

    fun paceOf(targets: SpeakingTargets) = TargetRange(targets.paceMinWpm, targets.paceMaxWpm)
    fun fillersOf(targets: SpeakingTargets) = TargetRange(0.0, targets.fillersMaxPer100Words)

    /** Established skill level (the baseline's own line, 3.5). */
    val AI_SKILL = TargetRange(3.5, 5.0)

    const val MAX_OPEN = 3

    /** Recordings behind a current measured value. */
    const val RECORDINGS_FOR_CURRENT = 3

    /** Separate days the target must be met on before a measured item is mastered. */
    const val MASTERY_DAYS = 3

    /** Separate sessions at or above the target before an AI-judged item is mastered (Hard Rule 6). */
    const val AI_MASTERY_SESSIONS = 2

    const val REVIEW_AFTER_DAYS = 7

    /** Moves smaller than this are reported as no change. */
    const val CHANGE_MARGIN_FILLERS = 0.5
    const val CHANGE_MARGIN_PACE = 5.0
    const val CHANGE_MARGIN_AI = 0.25
}
