package com.assistant.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.plan.WeaknessItem
import com.assistant.domain.plan.WeaknessPlan
import com.assistant.feature.plan.planItemTitle
import com.assistant.feature.plan.targetText
import com.assistant.feature.plan.valueText
import com.assistant.ui.titleRes

/**
 * Today's planned activities, ticked once practised today (P3.5, HP2). The one the Today card
 * already offers is marked "Up next" rather than shown as a second, unexplained copy (U0 finding 5).
 */
@Composable
fun TodayPlanCard(day: PlanDay, upNextId: String?, onOpenPlan: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPlan)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.home_plan_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.home_plan_minutes, day.plannedMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            day.items.take(MAX_ITEMS).forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // An empty circle until done, so an open item never looks finished.
                    Icon(
                        if (item.done) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                        contentDescription = stringResource(if (item.done) R.string.plan_done else R.string.home_plan_not_done),
                        tint = if (item.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.activity.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(R.string.drills_row_meta, stringResource(item.activity.area.titleRes), item.activity.estimatedMinutes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!item.done && item.activity.id == upNextId) {
                        Text(
                            stringResource(R.string.home_plan_up_next),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.home_open_plan),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** Home stays a glance; the plan screen lists everything. */
private const val MAX_ITEMS = 3

/** The open weakness items: now against target, with a bar for how far they still are (P3.5, HP3). */
@Composable
fun HomeWeaknessCard(plan: WeaknessPlan, onOpenPlan: () -> Unit) {
    if (plan.open.isEmpty() && plan.mastered.isEmpty()) return
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPlan)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.wp_section_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, contentDescription = null)
            }
            if (plan.open.isEmpty()) {
                Text(stringResource(R.string.home_weak_all_done), style = MaterialTheme.typography.bodyMedium)
            }
            plan.open.forEach { HomeWeaknessLine(it) }
        }
    }
}

@Composable
private fun HomeWeaknessLine(item: WeaknessItem) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(planItemTitle(item.key), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(
                stringResource(if (item.measured) R.string.wp_kind_measured else R.string.wp_kind_ai),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        // Full bar = at target; empty = no progress, or no data yet.
        LinearProgressIndicator(
            progress = { if (item.current == null) 0f else (1.0 - item.gap).toFloat() },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            item.current?.let { stringResource(R.string.home_weak_now, valueText(item.kind, it), targetText(item)) }
                ?: stringResource(R.string.home_weak_nodata, targetText(item)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A single row to the story bank (P3.5, HP4). */
@Composable
fun StoriesRow(onOpen: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AutoStories, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_stories_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.resource_stories_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
    }
}
