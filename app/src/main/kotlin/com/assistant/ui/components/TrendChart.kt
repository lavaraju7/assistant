package com.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.theme.AssistantTheme
import com.assistant.ui.theme.VaagmiTokens
import kotlin.math.roundToInt

/** A trend needs this many recordings; with fewer, the points are shown and the chart says so. */
const val TREND_MIN_POINTS = 3

/** The lowest and highest value a trend chart draws, taking the target band into account. */
data class ChartAxis(val min: Double, val max: Double) {
    val middle: Double get() = (min + max) / 2

    /** 0 at the bottom of the chart, 1 at the top. */
    fun fraction(value: Double): Float = ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()

    companion object {
        /** A little room above and below the values and the target; never a zero span, never below zero. */
        fun of(values: List<Double>, target: ClosedFloatingPointRange<Double>?): ChartAxis {
            val all = values + listOfNotNull(target?.start, target?.endInclusive)
            if (all.isEmpty()) return ChartAxis(0.0, 1.0)
            val low = all.min()
            val high = all.max()
            val pad = ((high - low) * 0.1).coerceAtLeast(0.5)
            return ChartAxis((low - pad).coerceAtLeast(0.0), high + pad)
        }
    }
}

/**
 * Measured values over time (DESIGN-SPEC.md section 4): a teal line over a teal-soft target band
 * with three axis labels. [summary] is the chart said in words, for screen readers.
 */
@Composable
fun TrendChart(
    values: List<Double>,
    summary: String,
    modifier: Modifier = Modifier,
    target: ClosedFloatingPointRange<Double>? = null,
    decimals: Int = 0
) {
    val scheme = MaterialTheme.colorScheme
    val axis = ChartAxis.of(values, target)
    val format: (Double) -> String = { if (decimals == 0) it.roundToInt().toString() else "%.${decimals}f".format(it) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        Row(
            Modifier.fillMaxWidth().height(200.dp).clearAndSetSemantics { contentDescription = summary },
            horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)
        ) {
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                listOf(axis.max, axis.middle, axis.min).forEach {
                    Text(format(it), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            val line = scheme.secondary
            val band = scheme.secondaryContainer
            val grid = scheme.outlineVariant
            Canvas(Modifier.weight(1f).fillMaxHeight().padding(vertical = VaagmiTokens.Space2)) {
                fun y(value: Double) = size.height * (1f - axis.fraction(value))
                if (target != null) {
                    val top = y(target.endInclusive)
                    drawRect(band, topLeft = Offset(0f, top), size = Size(size.width, y(target.start) - top))
                }
                listOf(axis.max, axis.middle, axis.min).forEach { drawLine(grid, Offset(0f, y(it)), Offset(size.width, y(it))) }
                val inset = 5.dp.toPx()
                val step = if (values.size > 1) (size.width - inset * 2) / (values.size - 1) else 0f
                val points = values.mapIndexed { i, value ->
                    Offset(if (values.size > 1) inset + i * step else size.width / 2, y(value))
                }
                if (points.size >= TREND_MIN_POINTS) {
                    val path = Path()
                    points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                    drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
                }
                points.forEach { drawCircle(line, radius = 4.dp.toPx(), center = it) }
            }
        }
        if (values.size < TREND_MIN_POINTS) {
            Text(
                stringResource(R.string.ds_trend_too_few, TREND_MIN_POINTS),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@VaagmiPreviews
@Composable
private fun TrendChartPreview() = AssistantTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(VaagmiTokens.Space4), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
            TrendChart(listOf(182.0, 171.0, 166.0, 151.0), "Pace going down", target = 120.0..160.0)
            TrendChart(listOf(6.2, 5.1), "Two recordings", decimals = 1)
        }
    }
}
