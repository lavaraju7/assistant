package com.assistant.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.ProcessingProgress
import com.assistant.domain.common.ProcessingStage
import com.assistant.domain.common.StageStatus

/**
 * The steps of a long operation, each done, running, waiting, skipped or failed (PLAN.md U2b,
 * UX redesign 3.5). One component for speech analysis and AI feedback, so both read alike.
 * No time estimate is shown: none is measured reliably.
 *
 * @param detail an extra line under the running step, for example how much feedback is written.
 * @param onCancel shows a Cancel button while a step runs; null for none.
 */
@Composable
fun ProcessingStagesCard(
    title: String,
    progress: ProcessingProgress,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onCancel: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (progress.attempt > 1) {
                Text(
                    text = stringResource(R.string.stage_second_attempt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            progress.stages.forEach { state ->
                StageRow(
                    label = stringResource(stageLabel(state.stage)),
                    status = state.status,
                    detail = detail.takeIf { state.status == StageStatus.RUNNING }
                )
            }
            if (onCancel != null && progress.current != null) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        }
    }
}

@Composable
private fun StageRow(label: String, status: StageStatus, detail: String?) {
    val statusText = stringResource(statusLabel(status))
    Row(
        // One announcement per step: "Transcribing speech, in progress".
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$label, $statusText" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (status) {
                StageStatus.RUNNING -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                StageStatus.DONE -> Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                StageStatus.WAITING -> Icon(Icons.Outlined.Circle, null, tint = MaterialTheme.colorScheme.outline)
                StageStatus.SKIPPED -> Icon(Icons.Outlined.RemoveCircleOutline, null, tint = MaterialTheme.colorScheme.outline)
                StageStatus.FAILED -> Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (status == StageStatus.RUNNING) FontWeight.SemiBold else FontWeight.Normal,
                color = when (status) {
                    StageStatus.FAILED -> MaterialTheme.colorScheme.error
                    StageStatus.WAITING, StageStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
            if (status == StageStatus.SKIPPED || status == StageStatus.FAILED) {
                Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@StringRes
fun stageLabel(stage: ProcessingStage): Int = when (stage) {
    ProcessingStage.READING_AUDIO -> R.string.stage_reading_audio
    ProcessingStage.FINDING_SPEECH -> R.string.stage_finding_speech
    ProcessingStage.TRANSCRIBING -> R.string.stage_transcribing
    ProcessingStage.TIMING_WORDS -> R.string.stage_timing_words
    ProcessingStage.MEASURING -> R.string.stage_measuring
    ProcessingStage.SAVING_REPORT -> R.string.stage_saving_report
    ProcessingStage.LOADING_MODEL -> R.string.stage_loading_model
    ProcessingStage.WRITING_FEEDBACK -> R.string.stage_writing_feedback
    ProcessingStage.CHECKING_FEEDBACK -> R.string.stage_checking_feedback
    ProcessingStage.SAVING_FEEDBACK -> R.string.stage_saving_feedback
    ProcessingStage.DOWNLOADING_MODEL -> R.string.stage_downloading_model
    ProcessingStage.CHECKING_MODEL -> R.string.stage_checking_model
}

@StringRes
private fun statusLabel(status: StageStatus): Int = when (status) {
    StageStatus.WAITING -> R.string.stage_status_waiting
    StageStatus.RUNNING -> R.string.stage_status_running
    StageStatus.DONE -> R.string.stage_status_done
    StageStatus.SKIPPED -> R.string.stage_status_skipped
    StageStatus.FAILED -> R.string.stage_status_failed
}
