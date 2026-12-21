package com.assistant.feature.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.FocusArea
import com.assistant.feature.home.BaselineMainCard
import com.assistant.ui.components.SectionHeader
import com.assistant.ui.components.VCard
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.descriptionRes
import com.assistant.ui.theme.VaagmiTokens
import com.assistant.ui.titleRes

/** At this width the four areas sit side by side; below it they pair up, and on a phone they stack. */
private val FOUR_ACROSS = 840.dp
private val TWO_ACROSS = 480.dp

/**
 * Improve before the first baseline (DESIGN-SPEC.md 6.5, empty state): not a blank page but the way in.
 * The starting-point card with its one primary action, the four areas and what each is about, and how
 * improvement is worked out. Once something is recorded the dashboard takes over.
 */
@Composable
fun ProgressIntro(state: ProgressUiState, onOpenBaseline: () -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val perRow = when {
            maxWidth >= FOUR_ACROSS -> 4
            maxWidth >= TWO_ACROSS -> 2
            else -> 1
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .readableContentWidth()
                .padding(horizontal = VaagmiTokens.Space4, vertical = VaagmiTokens.Space4),
            verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)
        ) {
            BaselineMainCard(state.baseline, onOpenBaseline)

            Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
                SectionHeader(stringResource(R.string.progress_intro_areas_title))
                Text(
                    stringResource(R.string.progress_intro_areas_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FocusArea.entries.chunked(perRow).forEach { rowAreas ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)
                    ) {
                        rowAreas.forEach { area -> AreaIntroCard(area, Modifier.weight(1f).fillMaxHeight()) }
                        // A short last row keeps its cards the same width as the others.
                        repeat(perRow - rowAreas.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            HowImprovementIsCalculated()
        }
    }
}

@Composable
private fun AreaIntroCard(area: FocusArea, modifier: Modifier) {
    VCard(modifier, compact = true) {
        Text(stringResource(area.titleRes), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(area.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** What the numbers are compared with, and why one answer never moves a rating (hard rules 5 and 6). */
@Composable
private fun HowImprovementIsCalculated() {
    VCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.progress_intro_how_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        listOf(
            R.string.progress_intro_how_baseline,
            R.string.progress_scoring_thresholds,
            R.string.progress_scoring_one_answer,
            R.string.progress_scoring_sources
        ).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
    }
}
