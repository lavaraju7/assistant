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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.feature.goals.titleRes
import com.assistant.feature.home.reasonText
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.PillChip
import com.assistant.ui.components.readableContentWidth

private val PinkAccent = Color(0xFFE0569B)

/**
 * Recommended drills (M11 Task 6, SPEC.md S5): filters, then every eligible activity in the same
 * order Home uses. Each row shows track, minutes, a reason tag and its full reason; activities that
 * need a missing model are shown but cannot start.
 */
@Composable
fun RecommendationsScreen(
    viewModel: RecommendationsViewModel,
    onNavigateBack: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { GradientTopBar(title = stringResource(R.string.resource_drills), onBack = onNavigateBack) }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DrillFilter.entries) { filter ->
                        FilterChip(
                            selected = state.filter == filter,
                            onClick = { viewModel.selectFilter(filter) },
                            label = { Text(stringResource(filter.labelRes())) }
                        )
                    }
                }
            }
            if (state.rows.isEmpty()) {
                item {
                    Text(stringResource(R.string.drills_empty), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(state.rows, key = { it.recommendation.activity.id }) { row ->
                DrillCard(
                    row = row,
                    isTopPick = row === state.allRows.firstOrNull(),
                    onStart = { onStartActivity(row.recommendation.activity) }
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun DrillCard(row: DrillRow, isTopPick: Boolean, onStart: () -> Unit) {
    val rec = row.recommendation
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(rec.activity.icon(), contentDescription = null, tint = PinkAccent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(rec.activity.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.drills_row_meta, stringResource(rec.track.titleRes()), rec.estimatedMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isTopPick) PillChip(stringResource(R.string.drills_top_pick), containerColor = PinkAccent.copy(alpha = 0.2f), contentColor = PinkAccent)
                    PillChip(stringResource(rec.reason.tagRes()))
                }
                Text(reasonText(rec.reason), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!row.canStart) {
                    Text(stringResource(R.string.drills_needs_model), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
            IconButton(
                onClick = onStart,
                enabled = row.canStart,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (row.canStart) PinkAccent else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.drills_start), tint = Color.White)
            }
        }
    }
}

private fun DrillFilter.labelRes(): Int = when (this) {
    DrillFilter.ALL -> R.string.drills_filter_all
    DrillFilter.COMMUNICATION -> R.string.drills_filter_communication
    DrillFilter.INTERVIEW -> R.string.drills_filter_interview
    DrillFilter.REVISION -> R.string.drills_filter_revision
}

private fun RecommendationReason.tagRes(): Int = when (this) {
    is RecommendationReason.ReviewDue -> R.string.drills_tag_review
    is RecommendationReason.WeakSkill -> R.string.drills_tag_weak
    is RecommendationReason.RecentSlip -> R.string.drills_tag_slip
    is RecommendationReason.WeakInContext -> R.string.drills_tag_context
    is RecommendationReason.FocusObjective -> R.string.drills_tag_focus
    is RecommendationReason.TrackPriority -> R.string.drills_tag_priority
    is RecommendationReason.NotPractisedRecently -> R.string.drills_tag_recent
    RecommendationReason.NewActivity -> R.string.drills_tag_new
    is RecommendationReason.StartingPoint -> R.string.drills_tag_start
}

private fun PracticeActivity.icon(): ImageVector = when (type) {
    ActivityType.DRILL -> Icons.Default.Mic
    ActivityType.CONVERSATION -> Icons.Default.Chat
    ActivityType.INTERVIEW -> if (loopId != null) Icons.Default.Route else when (interviewMode) {
        InterviewMode.BEHAVIOURAL -> Icons.Default.Groups
        InterviewMode.SCENARIO -> Icons.Default.Route
        else -> Icons.Default.Psychology
    }
}
