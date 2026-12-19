package com.assistant.ui.components

/**
 * A chart said in words, for screen readers and anyone who cannot read a line (PLAN.md U5e).
 * A change smaller than [FLAT_SHARE] of the chart's own range counts as level.
 */
data class ChartSummary(
    val count: Int,
    val first: Float,
    val last: Float,
    val lowest: Float,
    val highest: Float,
    val direction: Direction
) {
    enum class Direction { UP, DOWN, LEVEL }

    companion object {
        const val FLAT_SHARE = 0.1f

        /** Null for an empty chart. */
        fun of(values: List<Float>): ChartSummary? {
            if (values.isEmpty()) return null
            val lowest = values.min()
            val highest = values.max()
            val change = values.last() - values.first()
            val direction = when {
                values.size < 2 || kotlin.math.abs(change) <= (highest - lowest) * FLAT_SHARE -> Direction.LEVEL
                change > 0 -> Direction.UP
                else -> Direction.DOWN
            }
            return ChartSummary(values.size, values.first(), values.last(), lowest, highest, direction)
        }
    }
}
