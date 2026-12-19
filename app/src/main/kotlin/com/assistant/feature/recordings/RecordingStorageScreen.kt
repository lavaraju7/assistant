package com.assistant.feature.recordings

import com.assistant.ui.components.formatBytes
import com.assistant.ui.components.formatClock
import com.assistant.ui.components.formatListDateTime
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.RetentionSummary
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingItem
import java.util.Locale
import com.assistant.ui.components.readableContentWidth

@Composable
fun RecordingStorageScreen(
    viewModel: RecordingStorageViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenFeedback: (recordingId: String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RecordingStorageContent(
        uiState = uiState,
        onPlayRecording = viewModel::playRecording,
        onPausePlayback = viewModel::pausePlayback,
        onStopPlayback = viewModel::stopPlayback,
        onSeekTo = viewModel::seekTo,
        onDeleteRecording = viewModel::deleteRecording,
        onDeleteAllRecordings = viewModel::deleteAllRecordings,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
        onOpenFeedback = onOpenFeedback
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingStorageContent(
    uiState: RecordingStorageUiState,
    onPlayRecording: (RecordingItem) -> Unit,
    onPausePlayback: () -> Unit,
    onStopPlayback: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onDeleteRecording: (String) -> Unit,
    onDeleteAllRecordings: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenFeedback: (recordingId: String) -> Unit = {}
) {
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var recordingToDelete by remember { mutableStateOf<RecordingItem?>(null) }

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.recordings_title),
                onBack = onNavigateBack,
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
        ) {
            // Storage overview header
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.recordings_total_storage, formatBytes(uiState.totalStorageBytes)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.recordings_total_count, uiState.recordings.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    uiState.retention?.let { RetentionNotes(it) }
                    if (uiState.recordings.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { showDeleteAllDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.recordings_btn_delete_all))
                        }
                    }
                }
            }

            if (uiState.recordings.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = stringResource(R.string.recordings_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.recordings_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.recordings, key = { it.id }) { item ->
                        val isPlayingThis = uiState.currentlyPlayingId == item.id
                        RecordingCard(
                            recording = item,
                            isPlayingThis = isPlayingThis,
                            playbackStatus = if (isPlayingThis) uiState.playbackState.status else PlaybackStatus.IDLE,
                            playbackPositionMs = if (isPlayingThis) uiState.playbackState.currentPositionMs else 0L,
                            onPlay = { onPlayRecording(item) },
                            onPause = onPausePlayback,
                            onStop = onStopPlayback,
                            onSeek = onSeekTo,
                            onDelete = { recordingToDelete = item },
                            hasFeedback = item.id in uiState.recordingsWithFeedback,
                            onOpenFeedback = { onOpenFeedback(item.id) }
                        )
                    }
                }
            }
        }

        if (showDeleteAllDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteAllDialog = false },
                icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = { Text(stringResource(R.string.recordings_delete_all_dialog_title)) },
                text = { Text(stringResource(R.string.recordings_delete_all_dialog_desc)) },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteAllDialog = false
                            onDeleteAllRecordings()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(R.string.recordings_delete_all))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteAllDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }

        if (recordingToDelete != null) {
            AlertDialog(
                onDismissRequest = { recordingToDelete = null },
                icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = { Text(stringResource(R.string.recordings_delete_single_dialog_title)) },
                text = { Text(stringResource(R.string.recordings_delete_single_dialog_desc)) },
                confirmButton = {
                    Button(
                        onClick = {
                            val target = recordingToDelete
                            recordingToDelete = null
                            if (target != null) {
                                onDeleteRecording(target.id)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(R.string.btn_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { recordingToDelete = null }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }
    }
}

@Composable
fun RecordingCard(
    recording: RecordingItem,
    isPlayingThis: Boolean,
    playbackStatus: PlaybackStatus,
    playbackPositionMs: Long,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Long) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    hasFeedback: Boolean = false,
    onOpenFeedback: () -> Unit = {}
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatDate(recording.createdAt),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${formatClock(recording.durationMs)} • ${formatBytes(recording.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isPlaying = isPlayingThis && playbackStatus == PlaybackStatus.PLAYING
                    FilledTonalIconButton(
                        onClick = { if (isPlaying) onPause() else onPlay() }
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) stringResource(R.string.replay_pause) else stringResource(R.string.replay_play)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = onDelete,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.recordings_delete_recording))
                    }
                }
            }

            if (isPlayingThis) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatClock(playbackPositionMs),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = playbackPositionMs.toFloat().coerceIn(0f, recording.durationMs.toFloat()),
                        onValueChange = { onSeek(it.toLong()) },
                        valueRange = 0f..recording.durationMs.toFloat().coerceAtLeast(1f),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    Text(
                        text = formatClock(recording.durationMs),
                        style = MaterialTheme.typography.labelSmall
                    )
                    IconButton(onClick = onStop, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.chat_btn_stop), modifier = Modifier.size(18.dp))
                    }
                }
            }

            // A recording whose evaluation failed, or never ran, can be evaluated now (PLAN.md U2c).
            com.assistant.ui.components.FeedbackStatusRow(hasFeedback = hasFeedback, onOpenFeedback = onOpenFeedback)

            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.recordings_encrypted_at_rest_aes_gcm),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}


private fun formatDate(timestamp: Long): String = formatListDateTime(timestamp)

/** What is kept, for how long and why the rest stays (PLAN.md U5d), in words rather than a setting name. */
@Composable
private fun RetentionNotes(summary: RetentionSummary) {
    val policyText = when (summary.policy) {
        AudioRetentionPolicy.KEEP_FOREVER -> R.string.recordings_retention_forever
        AudioRetentionPolicy.THIRTY_DAYS -> R.string.recordings_retention_30_days
        AudioRetentionPolicy.DELETE_AFTER_ANALYSIS -> R.string.recordings_retention_after_analysis
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = stringResource(policyText),
        style = MaterialTheme.typography.bodyMedium
    )
    summary.nextDeletionAtMs?.let { next ->
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.recordings_retention_scheduled,
                summary.expiringCount,
                java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(next))
            ),
            style = MaterialTheme.typography.bodyMedium
        )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = stringResource(R.string.recordings_retention_kept_anyway),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = stringResource(R.string.recordings_retention_change),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
