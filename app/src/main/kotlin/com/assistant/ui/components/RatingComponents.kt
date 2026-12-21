package com.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.assistant.ui.theme.VaagmiTokens
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.theme.statusColors
import com.assistant.ui.theme.AssistantTheme
import java.util.Locale

/*
 * Shared rating and progress components (M11 Task 2).
 *
 * AI ratings are 1–5 bands, never percentages (A5, F12.3, decision 23): rings and bars are filled
 * from the band and labelled with it. Measured values use [MeasuredValueRow] with their real unit and
 * never share a ring or bar with an AI rating (Hard Rule 5).
 */

/** Fraction of a ring or bar for a 1–5 band. Null (no data) draws an empty track. */
fun bandFraction(level: Double?): Float = level?.let { ((it - 1.0) / 4.0).toFloat().coerceIn(0f, 1f) } ?: 0f

fun formatBand(level: Double): String = String.format(Locale.getDefault(), "%.1f", level)

/** "+0.4" or "-0.3" for a 7-day band change (S8); never a percentage. */
fun formatBandChange(change: Double): String = String.format(Locale.getDefault(), "%+.1f", change)

/** A ring filled from a 1–5 band and labelled "x.x / 5", or "–" with "Not enough data". */
@Composable
fun BandRing(
    label: String,
    level: Double?,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    onClick: (() -> Unit)? = null
) {
    FlatCard(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { bandFraction(level) },
                    modifier = Modifier.size(size),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(
                    text = level?.let { stringResource(R.string.home_progress_band, formatBand(it)) } ?: "–",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center)
            if (level == null) {
                Text(
                    stringResource(R.string.home_progress_no_data),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * One labelled AI rating as a bar (S1, S2, S4): name, "x.x / 5", optional 7-day change, and
 * "based on N sessions" when [sessionCount] is given. [level] null shows "Not enough data".
 */
@Composable
fun BandBar(
    label: String,
    level: Double?,
    modifier: Modifier = Modifier,
    sessionCount: Int? = null,
    change: Double? = null,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                text = level?.let { stringResource(R.string.home_progress_band, formatBand(it)) }
                    ?: stringResource(R.string.home_progress_no_data),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (level != null) FontWeight.Bold else FontWeight.Normal,
                color = if (level != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            change?.let {
                Spacer(Modifier.width(8.dp))
                Text(
                    formatBandChange(it),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (it >= 0) statusColors().good else MaterialTheme.colorScheme.error
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { bandFraction(level) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            drawStopIndicator = {}
        )
        sessionCount?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                androidx.compose.ui.res.pluralStringResource(R.plurals.home_progress_sessions, it, it),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * A measured speech value with its real unit (pace in wpm, pauses per minute, fillers per minute),
 * and its trend in words. Never a band, never averaged with AI ratings (Hard Rule 5).
 */
@Composable
fun MeasuredValueRow(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    trend: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            trend?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            text = value ?: stringResource(R.string.home_progress_no_data),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (value != null) FontWeight.Bold else FontWeight.Normal,
            color = if (value != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A segmented control on the neutral ground; the selected segment is a card (DESIGN-SPEC.md 2.4). */
@Composable
fun SegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VaagmiTokens.ControlRadius))
            .background(scheme.surfaceContainer)
            .padding(3.dp)
            .selectableGroup()
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(VaagmiTokens.ControlRadius - 3.dp))
                    .background(if (selected) scheme.surface else scheme.surfaceContainer)
                    .selectable(selected = selected, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = VaagmiTokens.CompactButtonHeight)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    option,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun RatingComponentsPreview() {
    AssistantTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SegmentedTabs(listOf("Overview", "Speech", "Skills"), selectedIndex = 0, onSelect = {})
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BandRing("Overall", 3.6, Modifier.weight(1f))
                BandRing("Delivery", null, Modifier.weight(1f))
            }
            BandBar("Answer structure", 3.8, sessionCount = 4, change = 0.4)
            BandBar("Clarity", null)
            MeasuredValueRow("Speaking pace", "142 wpm", trend = "Steady over your last 5 recordings")
        }
    }
}
