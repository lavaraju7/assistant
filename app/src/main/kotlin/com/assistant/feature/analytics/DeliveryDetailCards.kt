package com.assistant.feature.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.speech.metrics.BreathGroupMetrics
import com.assistant.domain.speech.metrics.IntonationSlope
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.PitchDetailMetrics
import com.assistant.domain.speech.metrics.SpeechReport
import java.util.Locale

/*
 * P2.2 Task 9 (SPEC AS1–AS5): the measurements added in report version 2. Every value is a
 * measurement with its unit and confidence badge; none is a score or a judgment (Hard Rules 5, 7).
 */

/** Where word times came from (AS1): the speech-timing model, or estimates. */
@Composable
fun WordTimingNote(report: SpeechReport, modifier: Modifier = Modifier) {
    val share = report.alignedWordShare
    val text = when {
        share == null -> stringResource(R.string.analytics_timing_estimated)
        else -> stringResource(R.string.analytics_timing_aligned, (share * 100).toInt())
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** Held sounds that may be "um"/"uh" the transcript dropped (AS3). Never part of any count. */
@Composable
fun SoundFillersNote(report: SpeechReport, modifier: Modifier = Modifier) {
    val n = report.possibleFillers.size
    if (n == 0) return
    Text(
        text = pluralStringResource(R.plurals.analytics_sound_fillers, n, n),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = modifier
    )
}

@Composable
fun BreathGroupsCard(breathGroups: Measured<BreathGroupMetrics>, onTapConfidence: () -> Unit, modifier: Modifier = Modifier) {
    val m = breathGroups.value
    DetailCard(stringResource(R.string.analytics_card_breath_title), Icons.Default.Air, breathGroups, onTapConfidence, modifier) {
        if (m.groups.isEmpty()) {
            Text(stringResource(R.string.analytics_breath_none), style = MaterialTheme.typography.bodySmall)
            return@DetailCard
        }
        ValueRow(
            stringResource(R.string.analytics_breath_count, m.groups.size),
            stringResource(R.string.analytics_breath_mean_words, String.format(Locale.getDefault(), "%.1f", m.meanWords))
        )
        ValueRow(
            stringResource(R.string.analytics_breath_mean_length, String.format(Locale.getDefault(), "%.1f", m.meanDurationMs / 1000.0)),
            stringResource(R.string.analytics_breath_longest, String.format(Locale.getDefault(), "%.1f", m.longestDurationMs / 1000.0))
        )
        if (m.longCount > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                pluralStringResource(R.plurals.analytics_breath_long, m.longCount, m.longCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PitchDetailCard(pitchDetail: Measured<PitchDetailMetrics>, onTapConfidence: () -> Unit, modifier: Modifier = Modifier) {
    val m = pitchDetail.value
    DetailCard(stringResource(R.string.analytics_card_pitch_detail_title), Icons.Default.GraphicEq, pitchDetail, onTapConfidence, modifier) {
        val ranged = m.sentences.filter { it.rangeSemitones != null }
        if (ranged.isEmpty()) {
            Text(stringResource(R.string.analytics_pitch_no_sentences), style = MaterialTheme.typography.bodySmall)
        } else {
            ranged.forEachIndexed { i, s ->
                val contour = when (s.finalContour) {
                    IntonationSlope.RISING -> stringResource(R.string.analytics_contour_rising)
                    IntonationSlope.FALLING -> stringResource(R.string.analytics_contour_falling)
                    IntonationSlope.FLAT -> stringResource(R.string.analytics_contour_flat)
                    null -> null
                }
                val range = stringResource(R.string.analytics_pitch_range, String.format(Locale.getDefault(), "%.1f", s.rangeSemitones))
                Text(
                    text = stringResource(R.string.analytics_pitch_sentence, i + 1, range) + (contour?.let { ", $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (m.flatStretches.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            m.flatStretches.forEach { f ->
                Text(
                    stringResource(
                        R.string.analytics_flat_stretch,
                        clock(f.startMs), clock(f.endMs), String.format(Locale.getDefault(), "%.1f", f.rangeSemitones)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DetailCard(
    title: String,
    icon: ImageVector,
    measured: Measured<*>,
    onTapConfidence: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                ConfidenceBadge(confidence = measured.confidence, onClick = onTapConfidence)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun ValueRow(left: String, right: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        Text(right, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.getDefault(), "%02d:%02d", s / 60, s % 60)
}
