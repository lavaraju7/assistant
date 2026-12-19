package com.assistant.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.ActivityProgress
import com.assistant.domain.practice.PracticeActivity
import com.assistant.ui.labelRes
import com.assistant.ui.titleRes

/**
 * One exercise, drawn the same way wherever it is listed (PLAN.md U4b, UX redesign 4): its title, a
 * line on what it is for, the area, length, difficulty and situation, and where the user stands with it
 * (new, due for revision, or done and when). [extra] holds what only one screen has, such as the reason
 * it was recommended. Status is words as well as colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseCard(
    activity: PracticeActivity,
    area: FocusArea,
    minutes: Int,
    progress: ActivityProgress,
    nowMs: Long,
    canStart: Boolean,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {}
) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(activity.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (activity.description.isNotBlank()) {
                    Text(activity.description, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    text = stringResource(
                        R.string.exercise_card_meta,
                        stringResource(area.titleRes), minutes,
                        stringResource(activity.difficulty.labelRes), stringResource(activity.situation.labelRes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PillChip(stringResource(progress.status.labelRes))
                    progress.daysSince(nowMs)?.let { days ->
                        Text(
                            text = if (days == 0) stringResource(R.string.exercise_card_today)
                            else pluralStringResource(R.plurals.exercise_card_days_ago, days, days),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }
                extra()
            }
            FilledIconButton(onClick = onStart, enabled = canStart) {
                Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.drills_start), modifier = Modifier.size(24.dp))
            }
        }
    }
}
