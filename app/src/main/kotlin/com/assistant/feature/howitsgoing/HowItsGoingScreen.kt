package com.assistant.feature.howitsgoing

import com.assistant.ui.components.FlatCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.attempt.FourWeekChange
import com.assistant.domain.attempt.FourWeekResult
import com.assistant.domain.attempt.Measure
import com.assistant.domain.attempt.NotEnoughEvidence
import com.assistant.domain.attempt.Verdict
import com.assistant.ui.components.ScreenTopBar
import com.assistant.ui.components.readableContentWidth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun HowItsGoingScreen(viewModel: HowItsGoingViewModel, onNavigateBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(topBar = { ScreenTopBar(title = stringResource(R.string.how_title), onBack = onNavigateBack) }) { innerPadding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.how_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PracticeCard(state)
            SuggestionsCard(state)
            DeliveryCard(state)
            WeaknessCard(state)
            Text(stringResource(R.string.how_local_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionCard(titleRes: Int, content: @Composable () -> Unit) {
    FlatCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun PracticeCard(state: HowItsGoingUiState) = SectionCard(R.string.how_practice_title) {
    if (!state.hasAnyPractice) {
        Text(stringResource(R.string.how_practice_none), style = MaterialTheme.typography.bodyMedium)
        return@SectionCard
    }
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    state.weeks.forEach { week ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.how_week_from, week.weekStart.format(format)), style = MaterialTheme.typography.bodyMedium)
            Text(
                pluralStringResource(R.plurals.how_practice_days, week.practiceDays, week.practiceDays),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SuggestionsCard(state: HowItsGoingUiState) = SectionCard(R.string.how_suggestions_title) {
    val outcomes = state.outcomes
    if (outcomes.started == 0) {
        Text(stringResource(R.string.how_suggestions_none), style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(stringResource(R.string.how_suggestions_counts, outcomes.started, outcomes.finished), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DeliveryCard(state: HowItsGoingUiState) = SectionCard(R.string.how_delivery_title) {
    state.fourWeek?.let { FourWeekText(it, state.measuredExerciseTitle) }
}

/** The four-week measure in words, or why there is not enough evidence yet. */
@Composable
internal fun FourWeekText(result: FourWeekResult, exerciseTitle: String?) {
    when (result) {
        is FourWeekResult.Insufficient -> {
            Text(stringResource(R.string.how_delivery_not_enough), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(
                    when (result.reason) {
                        NotEnoughEvidence.NO_REPEATED_EXERCISE -> R.string.how_delivery_reason_no_repeat
                        NotEnoughEvidence.TOO_FEW_ATTEMPTS -> R.string.how_delivery_reason_few
                        NotEnoughEvidence.TOO_CLOSE_TOGETHER -> R.string.how_delivery_reason_close
                    }
                ),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        is FourWeekResult.Measured -> {
            Text(
                stringResource(R.string.how_delivery_measured, exerciseTitle ?: result.exerciseId, result.attempts, result.spanDays),
                style = MaterialTheme.typography.bodyMedium
            )
            result.changes.forEach { ChangeLine(it) }
            Text(stringResource(R.string.how_delivery_measured_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChangeLine(change: FourWeekChange) {
    val label = stringResource(if (change.measure == Measure.PACE) R.string.how_measure_pace else R.string.how_measure_fillers)
    val verdict = stringResource(
        when (change.verdict) {
            Verdict.IN_RANGE -> R.string.how_verdict_in_range
            Verdict.TOWARD_TARGET -> R.string.how_verdict_toward
            Verdict.AWAY_FROM_TARGET -> R.string.how_verdict_away
            Verdict.NO_CLEAR_CHANGE -> R.string.how_verdict_none
        }
    )
    Text(
        stringResource(R.string.how_change_line, label, "%.0f".format(change.earlier), "%.0f".format(change.later), verdict),
        style = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun WeaknessCard(state: HowItsGoingUiState) = SectionCard(R.string.how_weaknesses_title) {
    val resolved = state.weaknessesResolved
    val open = state.weaknessesOpen
    if (resolved == null || open == null) {
        Text(stringResource(R.string.how_weaknesses_none), style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(stringResource(R.string.how_weaknesses_counts, resolved, open), style = MaterialTheme.typography.bodyMedium)
    }
}
