package com.assistant.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.plan.ChangeDirection
import com.assistant.domain.plan.ItemKind
import com.assistant.domain.plan.ItemStatus
import com.assistant.domain.plan.SinceLastPractice
import com.assistant.domain.plan.WeaknessItem
import com.assistant.domain.plan.WeaknessPlan
import java.text.DateFormat
import java.util.Date

/**
 * Time choices for today (P3.4, WP5): 10, 20 or 30 minutes, or the usual budget. Held in the
 * ViewModel for this screen only; nothing is saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeTodayChips(selected: Int?, choices: List<Int>, onSelect: (Int?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.wp_time_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { minutes ->
                FilterChip(
                    selected = selected == minutes,
                    onClick = { onSelect(minutes) },
                    label = { Text(stringResource(R.string.wp_time_minutes, minutes)) }
                )
            }
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(stringResource(R.string.wp_time_usual)) })
        }
    }
}

/** What changed since the last practice, and what was planned for yesterday and not done (WP5). */
@Composable
fun SinceLastPracticeCard(since: SinceLastPractice) {
    val last = since.lastPracticeAt ?: return
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.wp_since_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.wp_since_last, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(last))),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (since.changes.isEmpty()) {
                Text(stringResource(R.string.wp_since_no_change), style = MaterialTheme.typography.bodyMedium)
            }
            since.changes.forEach { change ->
                val title = planItemTitle(change.item.key)
                val before = valueText(change.item.kind, change.previous)
                val now = valueText(change.item.kind, change.item.current ?: change.previous)
                Text(
                    stringResource(
                        if (change.direction == ChangeDirection.IMPROVED) R.string.wp_since_improved else R.string.wp_since_slipped,
                        title, before, now
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (since.skipped.isNotEmpty()) {
                Text(
                    stringResource(R.string.wp_since_skipped, since.skipped.joinToString(", ") { it.title }),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** The open items with their progress, the waiting count and the done list (WP1–WP3). */
@Composable
fun WeaknessSection(plan: WeaknessPlan) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.wp_section_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.wp_section_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        plan.open.forEach { WeaknessCard(it) }
        if (plan.waiting > 0) {
            Text(
                pluralStringResource(R.plurals.wp_waiting, plan.waiting, plan.waiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (plan.mastered.isNotEmpty()) {
            Text(stringResource(R.string.wp_done_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            plan.mastered.forEach { WeaknessCard(it) }
        }
    }
}

@Composable
private fun WeaknessCard(item: WeaknessItem) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(planItemTitle(item.key), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(if (item.measured) R.string.wp_kind_measured else R.string.wp_kind_ai),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            val baseline = valueText(item.kind, item.baselineValue)
            Text(
                item.current?.let { stringResource(R.string.wp_row_values, baseline, valueText(item.kind, it)) }
                    ?: stringResource(R.string.wp_row_values_nodata, baseline),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(targetText(item), style = MaterialTheme.typography.bodyMedium)
            Text(
                evidenceText(item),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(
                    when (item.status) {
                        ItemStatus.IN_PROGRESS -> R.string.wp_status_progress
                        ItemStatus.REACHED -> R.string.wp_status_reached
                        ItemStatus.MASTERED -> R.string.wp_status_mastered
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun evidenceText(item: WeaknessItem): String = when (item.kind) {
    ItemKind.AI_SKILL -> pluralStringResource(R.plurals.wp_evidence_observations, item.evidenceCount, item.evidenceCount)
    else -> pluralStringResource(R.plurals.wp_evidence_recordings, item.evidenceCount, item.evidenceCount)
}

/** Baseline against now against target, once a week after the baseline (WP7). */
@Composable
fun WeeklyReviewCard(plan: WeaknessPlan) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.wp_review_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.wp_review_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            plan.all.forEach { item ->
                Text(
                    stringResource(
                        R.string.wp_review_row,
                        planItemTitle(item.key),
                        valueText(item.kind, item.baselineValue),
                        item.current?.let { valueText(item.kind, it) } ?: stringResource(R.string.wp_review_nodata),
                        targetText(item)
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** Shown when there is no baseline yet: the plan then behaves as before (WP8). */
@Composable
fun NoBaselineCard(onOpenBaseline: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.wp_no_baseline), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onOpenBaseline) { Text(stringResource(R.string.wp_start_baseline)) }
        }
    }
}
