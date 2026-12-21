package com.assistant.feature.history

import androidx.compose.runtime.remember
import com.assistant.ui.components.formatListDateTime
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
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
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.assistant.ui.components.EmptyStatePanel
import com.assistant.ui.components.SegmentedTabs
import com.assistant.ui.components.SourceLabel
import com.assistant.ui.components.VCard
import com.assistant.ui.components.formatClock
import kotlin.math.roundToInt
import com.assistant.ui.components.readableContentWidth

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onNavigateBack: () -> Unit,
    onSessionClick: (session: Session) -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenFeedback: (recordingId: String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            com.assistant.ui.components.ScreenTopBar(
                title = stringResource(R.string.history_title),
                onBack = onNavigateBack,
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        if (!uiState.isLoading && uiState.entries.isEmpty()) {
            EmptyStatePanel(
                title = stringResource(R.string.history_empty),
                body = stringResource(R.string.history_empty_body),
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SegmentedTabs(
                    options = listOf(
                        stringResource(R.string.history_filter_all),
                        stringResource(R.string.history_filter_practice),
                        stringResource(R.string.history_filter_conversation),
                        stringResource(R.string.history_filter_baseline)
                    ),
                    selectedIndex = uiState.filter.ordinal,
                    onSelect = { viewModel.selectFilter(HistoryFilter.entries[it]) }
                )
            }
            if (uiState.shown.isEmpty() && !uiState.isLoading) {
                item { Text(stringResource(R.string.history_filter_empty), style = MaterialTheme.typography.bodyMedium) }
            }
            items(uiState.shown, key = { it.session.id }) { entry ->
                // A practice recording without AI feedback, for example after a failed
                // evaluation, can be evaluated from here without recording again (PLAN.md U2c).
                val recordingId = PracticeSessions.recordingIdFor(entry.session.id)
                SessionItemCard(
                    entry = entry,
                    onClick = { onSessionClick(entry.session) },
                    onDelete = { viewModel.askDelete(entry) },
                    feedback = recordingId?.let { id ->
                        FeedbackLink(hasFeedback = id in uiState.recordingsWithFeedback, open = { onOpenFeedback(id) })
                    }
                )
            }
        }
    }

    uiState.pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text(stringResource(R.string.history_delete_session)) },
            text = {
                Text(
                    stringResource(
                        if (entry.session.type == SessionType.PRACTICE) R.string.history_delete_practice
                        else R.string.history_delete_conversation
                    )
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmDelete) { Text(stringResource(R.string.btn_delete)) } },
            dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text(stringResource(R.string.story_editor_cancel)) } }
        )
    }
}

/** A practice session's AI feedback state and the way to it. */
class FeedbackLink(val hasFeedback: Boolean, val open: () -> Unit)

@Composable
fun SessionItemCard(
    entry: HistoryEntry,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    feedback: FeedbackLink? = null
) {
    val session = entry.session
    val formattedDate = remember(session.startedAt) { formatListDateTime(session.startedAt) }

    val icon = when (session.type) {
        SessionType.CHAT -> Icons.AutoMirrored.Filled.Chat
        SessionType.PRACTICE -> Icons.Default.Mic
        SessionType.INTERVIEW -> Icons.Default.Psychology
    }
    val title = entry.exerciseTitle ?: stringResource(
        if (session.type == SessionType.CHAT) R.string.history_conversation else R.string.history_interview
    )

    VCard(Modifier.fillMaxWidth().clickable(onClick = onClick), compact = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = listOfNotNull(
                        formattedDate,
                        entry.durationSec?.let { formatClock((it * 1000).toLong()) }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                entry.wordsPerMinute?.let {
                    SourceLabel(measured = true)
                    Text(stringResource(R.string.wp_value_pace, it.roundToInt()), style = MaterialTheme.typography.bodyMedium)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.history_delete_session),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (feedback != null) {
            com.assistant.ui.components.FeedbackStatusRow(
                hasFeedback = feedback.hasFeedback,
                onOpenFeedback = feedback.open
            )
        }
    }
}
