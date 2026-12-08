package com.assistant.domain.learning

/**
 * This period against the previous one for a measured series (PRAGMA_FINDINGS S4): the values are
 * split in half by order, older half first, and the two halves' means compared. Measured data
 * only (Hard Rule 5); never used for model opinions.
 */
data class PeriodComparison(
    val thisPeriodAvg: Float,
    val previousPeriodAvg: Float,
    /** Change from the previous mean in percent; 0 when the previous mean is about zero. */
    val percentChange: Float,
    val isImproving: Boolean
) {
    companion object {
        private const val NEAR_ZERO = 0.001f

        /**
         * How many of [count] items, oldest first, belong to the previous period and to this one: the
         * older half (rounded down) and the rest. Shared by [of] and the exercise counts (G4).
         */
        fun periodSizes(count: Int): Pair<Int, Int> = (count / 2) to (count - count / 2)

        /** Null with fewer than two values, since there is nothing to compare. */
        fun of(valuesOldestFirst: List<Float>, lowerIsBetter: Boolean): PeriodComparison? {
            if (valuesOldestFirst.size < 2) return null
            val mid = periodSizes(valuesOldestFirst.size).first
            val previous = valuesOldestFirst.subList(0, mid).average().toFloat()
            val current = valuesOldestFirst.subList(mid, valuesOldestFirst.size).average().toFloat()
            val change = if (previous > NEAR_ZERO) (current - previous) / previous * 100f else 0f
            return PeriodComparison(
                thisPeriodAvg = current,
                previousPeriodAvg = previous,
                percentChange = change,
                isImproving = if (lowerIsBetter) current <= previous else current >= previous
            )
        }
    }
}
