package com.assistant.feature.recommendations

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.DurationBand
import com.assistant.domain.practice.Difficulty
import com.assistant.domain.practice.Situation
import com.assistant.ui.labelRes
import androidx.compose.ui.res.pluralStringResource
import com.assistant.ui.titleRes
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.feature.home.reasonText
import com.assistant.ui.components.readableContentWidth

/**
 * Recommended drills (M11 Task 6, SPEC.md S5): filters, then every eligible activity in the same
 * order Home uses. Each row shows focus area, minutes, a reason tag and its full reason; activities that
 * need a missing model are shown but cannot start.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RecommendationsScreen(
    viewModel: RecommendationsViewModel,
    onNavigateBack: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit,
    onOpenModels: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.resource_drills), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.components_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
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
                FilterSection(state = state, viewModel = viewModel)
            }
            // One status for the whole list; the rows below only say what they need.
            if (state.modelsMissing) {
                item {
                    com.assistant.ui.components.ModelStatusChip(
                        speech = if (state.hasSpeechModel) com.assistant.ui.components.ModelState.READY else com.assistant.ui.components.ModelState.MISSING,
                        ai = if (state.hasChatModel) com.assistant.ui.components.ModelState.READY else com.assistant.ui.components.ModelState.MISSING,
                        onSetUp = onOpenModels
                    )
                }
            }
            if (state.rows.isEmpty()) {
                item {
                    com.assistant.ui.components.EmptyStatePanel(
                        title = stringResource(R.string.drills_empty_title),
                        body = stringResource(R.string.drills_empty),
                        actionLabel = stringResource(R.string.drills_clear_filters).takeIf { state.filter.isActive },
                        onAction = viewModel::clearFilters
                    )
                }
            }
            items(state.rows, key = { it.recommendation.activity.id }) { row ->
                DrillCard(
                    row = row,
                    nowMs = state.nowMs,
                    onStart = { onStartActivity(row.recommendation.activity) },
                    onSetUp = onOpenModels
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** One drill with its single tag (DESIGN-SPEC.md 6.2) and the full reason it is offered. */
@Composable
private fun DrillCard(row: DrillRow, nowMs: Long, onStart: () -> Unit, onSetUp: () -> Unit) {
    val rec = row.recommendation
    com.assistant.ui.components.ExerciseCard(
        activity = rec.activity,
        kind = row.kind,
        area = rec.area,
        minutes = rec.estimatedMinutes,
        progress = row.progress,
        nowMs = nowMs,
        missingRoles = row.missingRoles,
        onStart = onStart,
        onSetUp = onSetUp,
        showSetUpAction = false
    ) {
        Text(reasonText(rec.reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The filters (PLAN.md U4c): area, situation, difficulty, length, and two about the user. They
 * combine; the count says how many exercises are left and "Clear filters" shows them all again.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilterSection(state: RecommendationsUiState, viewModel: RecommendationsViewModel) {
    val filter = state.filter
    com.assistant.ui.components.ExpandableSection(
        title = stringResource(R.string.drills_filters_title),
        summary = pluralStringResource(R.plurals.drills_result_count, state.resultCount, state.resultCount),
        initiallyExpanded = filter.isActive
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterGroup(R.string.drills_group_area) {
                FocusArea.entries.forEach { FilterChip(filter.area == it, { _ -> viewModel.toggleArea(it) }, stringResource(it.titleRes)) }
            }
            FilterGroup(R.string.drills_group_situation) {
                Situation.entries.forEach { FilterChip(filter.situation == it, { _ -> viewModel.toggleSituation(it) }, stringResource(it.labelRes)) }
            }
            FilterGroup(R.string.drills_group_difficulty) {
                Difficulty.entries.forEach { FilterChip(filter.difficulty == it, { _ -> viewModel.toggleDifficulty(it) }, stringResource(it.labelRes)) }
            }
            FilterGroup(R.string.drills_group_length) {
                DurationBand.entries.forEach { FilterChip(filter.duration == it, { _ -> viewModel.toggleDuration(it) }, stringResource(it.labelRes())) }
            }
            FilterGroup(R.string.drills_group_for_me) {
                FilterChip(filter.recommendedOnly, { _ -> viewModel.toggleRecommendedOnly() }, stringResource(R.string.drills_filter_for_me))
                FilterChip(filter.dueOnly, { _ -> viewModel.toggleDueOnly() }, stringResource(R.string.drills_filter_revision))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.drills_result_count, state.resultCount, state.resultCount),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                if (filter.isActive) {
                    androidx.compose.material3.TextButton(onClick = viewModel::clearFilters) { Text(stringResource(R.string.drills_clear_filters)) }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(@androidx.annotation.StringRes label: Int, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) { chips() }
    }
}

@Composable
private fun FilterChip(selected: Boolean, onClick: (Boolean) -> Unit, label: String) {
    FilterChip(selected = selected, onClick = { onClick(!selected) }, label = { Text(label) })
}

private fun DurationBand.labelRes(): Int = when (this) {
    DurationBand.SHORT -> R.string.drills_length_short
    DurationBand.MEDIUM -> R.string.drills_length_medium
    DurationBand.LONG -> R.string.drills_length_long
}
