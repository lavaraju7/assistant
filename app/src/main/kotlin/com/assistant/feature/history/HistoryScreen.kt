package com.assistant.feature.history

import androidx.compose.runtime.remember
import com.assistant.ui.components.formatListDateTime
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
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
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.history_title),
                onBack = onNavigateBack,
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        if (uiState.sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .readableContentWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .readableContentWidth()
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                items(uiState.sessions, key = { it.id }) { session ->
                    // A practice recording without AI feedback, for example after a failed
                    // evaluation, can be evaluated from here without recording again (PLAN.md U2c).
                    val recordingId = PracticeSessions.recordingIdFor(session.id)
                    SessionItemCard(
                        session = session,
                        onClick = { onSessionClick(session) },
                        onDelete = { viewModel.deleteSession(session.id) },
                        feedback = recordingId?.let { id ->
                            FeedbackLink(hasFeedback = id in uiState.recordingsWithFeedback, open = { onOpenFeedback(id) })
                        }
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

/** A practice session's AI feedback state and the way to it. */
class FeedbackLink(val hasFeedback: Boolean, val open: () -> Unit)

@Composable
fun SessionItemCard(
    session: Session,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    feedback: FeedbackLink? = null
) {
    val formattedDate = remember(session.startedAt) { formatListDateTime(session.startedAt) }

    val icon = when (session.type) {
        SessionType.CHAT -> Icons.AutoMirrored.Filled.Chat
        SessionType.PRACTICE -> Icons.Default.Mic
        SessionType.INTERVIEW -> Icons.Default.Psychology
    }

    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = session.type.name,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            // A label, not a button: a clickable chip here swallowed taps on the row (M11 Task 11).
                            com.assistant.ui.components.PillChip(text = session.status.name)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.history_delete_session),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (feedback != null) {
                com.assistant.ui.components.FeedbackStatusRow(
                    hasFeedback = feedback.hasFeedback,
                    onOpenFeedback = feedback.open,
                    modifier = Modifier.padding(start = 60.dp, end = 8.dp, bottom = 4.dp)
                )
            }
        }
    }
}

