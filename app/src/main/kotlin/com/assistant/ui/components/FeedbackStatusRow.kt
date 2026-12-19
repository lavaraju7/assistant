package com.assistant.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.assistant.R

/**
 * Whether a recording has AI feedback, with the way to it (PLAN.md U2c). Without feedback, for
 * example after a failed evaluation, the button runs it again from the saved transcript: no new
 * recording is needed. Shared by Recordings and History so both say the same thing.
 */
@Composable
fun FeedbackStatusRow(hasFeedback: Boolean, onOpenFeedback: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(if (hasFeedback) R.string.feedback_status_ready else R.string.feedback_status_missing),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onOpenFeedback) {
            Text(stringResource(if (hasFeedback) R.string.feedback_action_open else R.string.feedback_action_get))
        }
    }
}
