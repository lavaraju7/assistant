package com.assistant.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.learning.Milestone
import com.assistant.feature.howitsgoing.FourWeekText
import com.assistant.ui.components.VCard
import com.assistant.ui.theme.VaagmiTokens
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The weekly summary and any new milestones (PLAN.md X6). Text buttons only: Home keeps one primary. */
@Composable
fun EngagementCards(viewModel: EngagementViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
        state.summary?.let { summary ->
            VCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.engagement_week_title), style = MaterialTheme.typography.titleMedium)
                Text(pluralStringResource(R.plurals.how_practice_days, summary.practiceDays, summary.practiceDays))
                if (summary.started > 0) {
                    Text(stringResource(R.string.how_suggestions_counts, summary.started, summary.finished))
                }
                state.fourWeek?.let { FourWeekText(it, state.measuredExerciseTitle) }
                TextButton(onClick = viewModel::dismissSummary) { Text(stringResource(R.string.btn_dismiss)) }
            }
        }
        if (state.milestones.isNotEmpty()) {
            VCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.engagement_milestones_title), style = MaterialTheme.typography.titleMedium)
                val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                state.milestones.forEach { reached ->
                    val text = stringResource(milestoneText(reached.milestone))
                    Text(reached.date?.let { stringResource(R.string.engagement_milestone_dated, text, it.format(format)) } ?: text)
                }
                TextButton(onClick = viewModel::dismissMilestones) { Text(stringResource(R.string.btn_dismiss)) }
            }
        }
    }
}

private fun milestoneText(milestone: Milestone): Int = when (milestone) {
    Milestone.FIRST_RECORDING -> R.string.milestone_first_recording
    Milestone.FIRST_BASELINE -> R.string.milestone_first_baseline
    Milestone.FIRST_REPEAT -> R.string.milestone_first_repeat
    Milestone.FOUR_DAYS_IN_MONTH -> R.string.milestone_four_days
    Milestone.TWELVE_DAYS_IN_MONTH -> R.string.milestone_twelve_days
    Milestone.WEAKNESS_MASTERED -> R.string.milestone_mastered
}
