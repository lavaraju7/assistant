package com.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.theme.AssistantTheme
import com.assistant.ui.theme.VaagmiTokens

/**
 * Recent sound levels as bars, newest on the right. [levels] are 0..1. While [paused] the bars are
 * frozen and dimmed, and a "Paused" label sits over them, so paused never looks like recording.
 */
@Composable
fun Waveform(levels: List<Float>, paused: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(if (paused) R.string.ds_wave_paused else R.string.ds_wave_live)
    val bar = if (paused) scheme.outline else scheme.secondary
    Box(modifier.fillMaxWidth().height(64.dp).clearAndSetSemantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            if (levels.isEmpty()) return@Canvas
            val slot = size.width / levels.size
            val barWidth = (slot * 0.6f).coerceAtLeast(2f)
            levels.forEachIndexed { i, raw ->
                val h = (raw.coerceIn(0f, 1f) * size.height).coerceAtLeast(barWidth)
                drawRoundRect(
                    color = bar,
                    topLeft = Offset(i * slot + (slot - barWidth) / 2, (size.height - h) / 2),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2)
                )
            }
        }
        if (paused) {
            Text(
                stringResource(R.string.ds_rec_paused),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurface,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.surface)
                    .border(1.dp, scheme.outlineVariant, CircleShape)
                    .padding(horizontal = VaagmiTokens.Space3, vertical = VaagmiTokens.Space1)
            )
        }
    }
}

/** Test tag of the main (72 dp coral) recording control. */
const val RECORD_MAIN_CONTROL_TAG = "record_main_control"

/**
 * The record controls (DESIGN-SPEC.md 6.3): a 72 dp coral main control and, while a take is under
 * way, a 56 dp outlined one beside it. Ready: Record. Recording: Stop, with Pause beside it.
 * Paused: Resume (mic icon), with Stop beside it. Stopping: a spinner in place of Stop. Stopped:
 * no control. [vertical] stacks them, for a landscape phone. The state is spoken as it changes.
 */
@Composable
fun RecordingControls(
    state: RecState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val status = stringResource(
        when (state) {
            RecState.READY -> R.string.ds_rec_ready
            RecState.RECORDING -> R.string.ds_rec_recording
            RecState.PAUSED -> R.string.ds_rec_paused
            RecState.STOPPING -> R.string.ds_rec_stopping
            RecState.STOPPED -> R.string.ds_rec_stopped
        }
    )
    val buttons: @Composable () -> Unit = {
        // The outlined control: Pause while recording, Stop while paused.
        if (state == RecState.RECORDING || state == RecState.PAUSED) {
            val paused = state == RecState.PAUSED
            OutlinedIconButton(
                onClick = if (paused) onStop else onPause,
                modifier = Modifier.size(VaagmiTokens.SecondaryRoundButton),
                border = BorderStroke(VaagmiTokens.BorderWidth, VaagmiTokens.colors.buttonOutline)
            ) {
                Icon(
                    if (paused) Icons.Outlined.Stop else Icons.Outlined.Pause,
                    contentDescription = stringResource(if (paused) R.string.ds_rec_stop else R.string.ds_rec_pause)
                )
            }
        }
        if (state != RecState.STOPPED) {
            val stopping = state == RecState.STOPPING
            val saving = stringResource(R.string.ds_rec_stopping)
            FilledIconButton(
                onClick = when (state) {
                    RecState.RECORDING -> onStop
                    RecState.PAUSED -> onResume
                    else -> onStart
                },
                enabled = !stopping,
                modifier = Modifier
                    .size(VaagmiTokens.RecordButton)
                    .testTag(RECORD_MAIN_CONTROL_TAG)
                    .then(if (stopping) Modifier.semantics { contentDescription = saving } else Modifier),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    disabledContainerColor = scheme.primary,
                    disabledContentColor = scheme.onPrimary
                )
            ) {
                if (stopping) {
                    CircularProgressIndicator(Modifier.size(VaagmiTokens.IconNav), color = scheme.onPrimary, strokeWidth = 2.dp)
                } else {
                    val recording = state == RecState.RECORDING
                    Icon(
                        if (recording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                        contentDescription = stringResource(
                            when (state) {
                                RecState.RECORDING -> R.string.ds_rec_stop
                                RecState.PAUSED -> R.string.ds_rec_resume
                                else -> R.string.ds_rec_start
                            }
                        ),
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
        if (vertical) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) { buttons() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space6)) { buttons() }
        }
        Text(
            status,
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

/**
 * False when the user turned animations off (Settings > Accessibility, or developer options set
 * the animator duration scale to 0). Moving decorations then stay still (DESIGN-SPEC.md 2.6, 6.3).
 */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/**
 * A line of values over time with an optional target band. Under [minimumPoints] values it shows
 * how many are needed instead of a line; [summary] is the chart's spoken description.
 */
@Composable
fun TrendChart(
    values: List<Double>,
    summary: String,
    modifier: Modifier = Modifier,
    scale: TargetScale? = null,
    target: ClosedFloatingPointRange<Double>? = null,
    minimumPoints: Int = 3
) {
    val scheme = MaterialTheme.colorScheme
    if (values.size < minimumPoints) {
        Box(
            modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(VaagmiTokens.ControlRadius)).background(scheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.ds_trend_too_few, minimumPoints),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
        }
        return
    }
    val axis = scale ?: TargetScale(values.min() - 1.0, values.max() + 1.0)
    val line = scheme.secondary
    val band = scheme.secondaryContainer
    val grid = scheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(160.dp).clearAndSetSemantics { contentDescription = summary }) {
        fun y(v: Double) = size.height * (1f - axis.fraction(v))
        if (target != null) {
            val top = y(target.endInclusive)
            drawRect(band, topLeft = Offset(0f, top), size = Size(size.width, y(target.start) - top))
        }
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(0f, y(v)) else path.lineTo(i * step, y(v)) }
        drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        values.forEachIndexed { i, v -> drawCircle(line, radius = 3.5.dp.toPx(), center = Offset(i * step, y(v))) }
    }
}

@VaagmiPreviews
@Composable
private fun RecordingPreview() = AssistantTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(VaagmiTokens.Space4), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
            val levels = List(40) { i -> ((i * 37) % 11) / 10f }
            Waveform(levels, paused = false)
            Waveform(levels, paused = true)
            RecordingControls(RecState.RECORDING, {}, {}, {}, {})
            RecordingControls(RecState.READY, {}, {}, {}, {})
            TrendChart(listOf(172.0, 165.0, 160.0, 158.0, 151.0), "Pace fell from 172 to 151 words a minute", scale = TargetScale(100.0, 200.0), target = 120.0..160.0)
            TrendChart(listOf(150.0), "Not enough recordings")
        }
    }
}
