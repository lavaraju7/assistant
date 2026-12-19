package com.assistant.domain.attempt

/**
 * The aim a measure moves towards: pace in words a minute and fillers per 100 words. The caller
 * supplies it (the plan owns these numbers), so this package depends on no other.
 */
data class MeasureTargets(
    val pace: ClosedFloatingPointRange<Double>,
    val fillersPer100Words: ClosedFloatingPointRange<Double>
)

enum class Verdict {
    /** Both halves are inside the target range, so there is nothing to improve. */
    IN_RANGE,

    /** The later median is clearly nearer the target than the earlier one. */
    TOWARD_TARGET,

    /** The later median is clearly further from the target. */
    AWAY_FROM_TARGET,

    /** The difference is within the usual run-to-run wobble. */
    NO_CLEAR_CHANGE
}

data class FourWeekChange(val measure: Measure, val earlier: Double, val later: Double, val verdict: Verdict)

enum class NotEnoughEvidence {
    /** No exercise was done twice in the last four weeks that can be compared. */
    NO_REPEATED_EXERCISE,

    /** An exercise was repeated, but fewer than [FourWeekMeasure.MIN_ATTEMPTS] usable times. */
    TOO_FEW_ATTEMPTS,

    /** Enough attempts, but all within less than [FourWeekMeasure.MIN_SPAN_DAYS] days. */
    TOO_CLOSE_TOGETHER
}

sealed interface FourWeekResult {
    data class Measured(
        val exerciseId: String,
        val attempts: Int,
        val spanDays: Int,
        val changes: List<FourWeekChange>
    ) : FourWeekResult

    data class Insufficient(val reason: NotEnoughEvidence) : FourWeekResult
}

/**
 * Whether the user's delivery has changed over four weeks (PLAN.md U6e). Written down first:
 *
 * - **Comparable:** attempts at the same exercise, each one usable as in [AttemptComparisons]:
 *   enough words, long enough, measures stored, and not recognised with low confidence. Different
 *   exercises are never mixed (pace on a different task says nothing).
 * - **Window:** the last [WINDOW_DAYS] days.
 * - **Minimum evidence:** one exercise with at least [MIN_ATTEMPTS] usable attempts spread over at
 *   least [MIN_SPAN_DAYS] days. The earlier half and the later half each hold at least two.
 * - **Improved:** only measures with a target (pace, fillers). The median of the later half is
 *   compared with the median of the earlier half; it counts only if it moved towards the target
 *   by more than the run-to-run wobble ([AttemptComparisons.sameWithin]). Length and pauses have no
 *   target, so they are never called improved.
 * - **Never:** an AI rating is not used, and this changes no skill (Hard Rules 5 and 6). Without
 *   enough evidence the answer is [FourWeekResult.Insufficient] and no improvement is claimed.
 */
object FourWeekMeasure {
    const val WINDOW_DAYS = 28
    const val MIN_ATTEMPTS = 4
    const val MIN_SPAN_DAYS = 14

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun of(attempts: List<Attempt>, nowMs: Long, targets: MeasureTargets): FourWeekResult {
        val since = nowMs - WINDOW_DAYS * DAY_MS
        val usable = attempts
            .filter { it.completedAt in (since + 1)..nowMs && it.exerciseId.isNotBlank() && isUsable(it) }
            .groupBy { it.exerciseId }
            .mapValues { (_, list) -> list.sortedBy { it.completedAt } }

        val qualifying = usable.filterValues { it.size >= MIN_ATTEMPTS && spanDays(it) >= MIN_SPAN_DAYS }
        if (qualifying.isEmpty()) {
            val reason = when {
                usable.values.none { it.size >= 2 } -> NotEnoughEvidence.NO_REPEATED_EXERCISE
                usable.values.any { it.size >= MIN_ATTEMPTS } -> NotEnoughEvidence.TOO_CLOSE_TOGETHER
                else -> NotEnoughEvidence.TOO_FEW_ATTEMPTS
            }
            return FourWeekResult.Insufficient(reason)
        }
        val (exerciseId, list) = qualifying.entries
            .sortedWith(compareByDescending<Map.Entry<String, List<Attempt>>> { it.value.size }.thenByDescending { it.value.last().completedAt })
            .first()
        val half = list.size / 2
        val earlier = list.take(half).map { it.facts!! }
        val later = list.drop(half).map { it.facts!! }
        val changes = listOf(
            change(Measure.PACE, median(earlier.map { it.wordsPerMinute }), median(later.map { it.wordsPerMinute }), targets.pace),
            change(Measure.FILLERS, median(earlier.map { it.fillersPer100Words }), median(later.map { it.fillersPer100Words }), targets.fillersPer100Words)
        )
        return FourWeekResult.Measured(exerciseId, list.size, spanDays(list), changes)
    }

    private fun isUsable(a: Attempt): Boolean {
        val f = a.facts ?: return false
        return a.wordCount >= AttemptComparisons.MIN_WORDS &&
            f.durationSec >= AttemptComparisons.MIN_DURATION_SEC &&
            f.confidence != com.assistant.domain.speech.metrics.MetricConfidence.LOW
    }

    private fun spanDays(list: List<Attempt>): Int = ((list.last().completedAt - list.first().completedAt) / DAY_MS).toInt()

    private fun change(measure: Measure, earlier: Double, later: Double, target: ClosedFloatingPointRange<Double>): FourWeekChange {
        val before = distance(earlier, target)
        val after = distance(later, target)
        val wobble = AttemptComparisons.sameWithin(measure)
        val verdict = when {
            before == 0.0 && after == 0.0 -> Verdict.IN_RANGE
            before - after > wobble -> Verdict.TOWARD_TARGET
            after - before > wobble -> Verdict.AWAY_FROM_TARGET
            else -> Verdict.NO_CLEAR_CHANGE
        }
        return FourWeekChange(measure, earlier, later, verdict)
    }

    private fun distance(value: Double, target: ClosedFloatingPointRange<Double>): Double = when {
        value < target.start -> target.start - value
        value > target.endInclusive -> value - target.endInclusive
        else -> 0.0
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}
