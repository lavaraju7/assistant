package com.assistant.feature.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.session.ChatSummary
import com.assistant.ui.components.SourceLabel

/** What was said (counted) and what the user's own ratings said about it (AI opinion). */
@Composable
internal fun ChatSummaryDialog(
    summary: ChatSummary,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onPractise: (exerciseId: String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_summary_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceLabel(measured = true)
                Text(
                    pluralStringResource(R.plurals.chat_summary_messages, summary.messages, summary.messages) + " · " +
                        pluralStringResource(R.plurals.chat_summary_words, summary.words, summary.words)
                )
                if (summary.ratedMessages == 0) {
                    Text(stringResource(R.string.chat_summary_none_rated), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    SourceLabel(measured = false)
                    Text(pluralStringResource(R.plurals.chat_summary_rated, summary.ratedMessages, summary.ratedMessages))
                    if (summary.strengths.isNotEmpty()) {
                        Text(stringResource(R.string.chat_summary_strengths), style = MaterialTheme.typography.titleSmall)
                        summary.strengths.forEach { Text(it) }
                    }
                    if (summary.focus.isNotEmpty()) {
                        Text(stringResource(R.string.chat_summary_focus), style = MaterialTheme.typography.titleSmall)
                        summary.focus.forEach { Text(stringResource(R.string.chat_summary_focus_line, it.point, it.suggestion)) }
                    }
                }
                summary.exerciseId?.let { exerciseId ->
                    TextButton(onClick = { onPractise(exerciseId) }) { Text(stringResource(R.string.chat_summary_practise)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onNewChat) { Text(stringResource(R.string.chat_btn_new)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_dismiss)) } }
    )
}
