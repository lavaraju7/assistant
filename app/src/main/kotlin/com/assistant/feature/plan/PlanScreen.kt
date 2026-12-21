package com.assistant.feature.plan

import com.assistant.ui.components.FlatCard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.titleRes
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.practice.PracticeActivity
import com.assistant.feature.home.reasonText
import com.assistant.ui.components.KindTag
import com.assistant.ui.components.PracticeKind
import com.assistant.ui.components.ScreenTopBar
import com.assistant.ui.components.SectionHeader
import com.assistant.ui.components.readableContentWidth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * "Your plan" (P2.4 Task 10): seven days, each with activities filling the daily minutes, the
 * reason for each, and today's done items ticked from practice actually recorded.
 */
@Composable
fun PlanScreen(
    viewModel: PlanViewModel,
    onNavigateBack: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit,
    onOpenBaseline: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(topBar = { ScreenTopBar(title = stringResource(R.string.plan_title), onBack = onNavigateBack) }) { innerPadding ->
        val plan = state.plan
        if (state.isLoading || plan == null) {
            com.assistant.ui.components.LoadingState(Modifier.padding(innerPadding))
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.plan_intro, state.dailyMinutes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Weakness plan (P3.4): from the latest baseline; without one the screen is as it was.
            val weakness = state.weaknessPlan
            if (weakness == null) {
                item { NoBaselineCard(onOpenBaseline) }
            } else {
                state.summary?.let { summary ->
                    item { WeeklyObjectiveCard(weakness, summary, hasPractised = state.since != null) }
                }
                item { WeaknessSection(weakness) }
                state.since?.let { since -> item { SinceLastPracticeCard(since) } }
                if (state.reviewDue) item { WeeklyReviewCard(weakness) }
            }
            if (state.reviewsWaiting > 0) {
                item {
                    Text(
                        androidx.compose.ui.res.pluralStringResource(R.plurals.home_reviews_waiting, state.reviewsWaiting, state.reviewsWaiting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { TimeTodayChips(state.todayMinutes, PlanUiState.TIME_CHOICES, viewModel::selectTodayMinutes) }
            // Baseline tasks measure where you start and are not in the plan; everything below is practice.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SectionHeader(stringResource(R.string.plan_regular_title))
                    Text(
                        stringResource(R.string.plan_regular_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            plan.days.forEachIndexed { index, day ->
                item(key = day.date.toString()) { DayHeader(day, index) }
                if (day.items.isEmpty()) {
                    item(key = "${day.date}-empty") {
                        Text(stringResource(R.string.plan_day_empty), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(day.items, key = { "${day.date}-${it.activity.id}" }) { item ->
                    PlanItemCard(
                        item = item,
                        onStart = {
                            viewModel.started(item.activity, item)
                            onStartActivity(item.activity)
                        },
                        // Only today's open items can be skipped or moved.
                        onSkip = if (index == 0 && !item.done) ({ viewModel.skipToday(item.activity, item) }) else null,
                        onMove = if (index == 0 && !item.done) ({ viewModel.moveToTomorrow(item.activity, item) }) else null
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun DayHeader(day: PlanDay, index: Int) {
    val name = when (index) {
        0 -> stringResource(R.string.plan_today)
        1 -> stringResource(R.string.plan_tomorrow)
        else -> day.date.format(DateTimeFormatter.ofPattern("EEEE"))
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.plan_day_meta, day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), day.plannedMinutes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (index != 0) DayProgress(day, isToday = false)
        }
        if (index == 0) DayProgress(day, isToday = true)
    }
}

@Composable
private fun PlanItemCard(item: PlannedItem, onStart: () -> Unit, onSkip: (() -> Unit)?, onMove: (() -> Unit)?) {
    FlatCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KindTag(PracticeKind.of(null, item.reason))
                Text(item.activity.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.drills_row_meta, stringResource(item.activity.area.titleRes), item.activity.estimatedMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Why this exercise is here: the ranker's own reason, in the same words Home uses.
                Text(
                    stringResource(R.string.plan_why, reasonText(item.reason)),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (onSkip != null && onMove != null) {
                    Row {
                        androidx.compose.material3.TextButton(onClick = onSkip) { Text(stringResource(R.string.plan_skip_today)) }
                        androidx.compose.material3.TextButton(onClick = onMove) { Text(stringResource(R.string.plan_move_tomorrow)) }
                    }
                }
            }
            if (item.done) {
                Icon(Icons.Default.CheckCircle, contentDescription = stringResource(R.string.plan_done),
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            } else {
                IconButton(onClick = onStart) {
                    Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.drills_start))
                }
            }
        }
    }
}
