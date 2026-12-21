package com.assistant.feature.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.AreaProgress
import com.assistant.domain.learning.CombinedProgress
import com.assistant.domain.plan.WeaknessItem
import com.assistant.feature.plan.planItemTitle
import com.assistant.feature.plan.targetText
import com.assistant.feature.plan.valueText
import com.assistant.ui.components.EmptyStatePanel
import com.assistant.ui.components.ExpandableSection
import com.assistant.ui.components.ScreenTopBar
import com.assistant.ui.components.PeriodSelector
import com.assistant.ui.components.PracticeStatsRow
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.SecondaryButton
import com.assistant.ui.components.SourceLabel
import com.assistant.ui.components.TrendChart
import com.assistant.ui.components.VCard
import com.assistant.ui.components.formatBand
import com.assistant.ui.components.formatBandChange
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.theme.VaagmiTokens
import com.assistant.ui.titleRes
import kotlin.math.roundToInt

/** Below this width the skill overview and the trends are stacked (DESIGN-SPEC.md 2.5, 6.5). */
private val EXPANDED_WIDTH = 840.dp

/**
 * Progress (DESIGN-SPEC.md 6.5): the most important improvement first, then the four areas, then the
 * measured trends, then how scoring works. The older detail sits behind expandable sections.
 */
@Composable
fun ProgressDashboardScreen(
    viewModel: ProgressViewModel,
    modifier: Modifier = Modifier,
    onOpenArea: (FocusArea) -> Unit = {},
    onOpenPlan: () -> Unit = {},
    onOpenHowItsGoing: () -> Unit = {},
    onOpenBaseline: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        // A top-level tab: no back arrow (found on device, M11 Task 11).
        topBar = { ScreenTopBar(title = stringResource(R.string.progress_title)) },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (state.isEmpty) {
            EmptyProgress(state, onOpenBaseline, Modifier.padding(innerPadding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = VaagmiTokens.Space4),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = VaagmiTokens.Space4),
            verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)
        ) {
            item { MostImportantCard(state, onOpenPlan, onOpenBaseline) }
            item {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= EXPANDED_WIDTH) {
                        Row(horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space5)) {
                            SkillOverview(state, onOpenArea, Modifier.weight(0.4f))
                            Trends(state, viewModel::selectPeriod, Modifier.weight(0.6f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
                            SkillOverview(state, onOpenArea)
                            Trends(state, viewModel::selectPeriod)
                        }
                    }
                }
            }
            item {
                ExpandableSection(title = stringResource(R.string.progress_scoring_title)) {
                    Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
                        listOf(
                            R.string.progress_scoring_thresholds,
                            R.string.progress_scoring_one_answer,
                            R.string.progress_scoring_sources
                        ).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            state.weaknessPlan?.let { plan ->
                item {
                    ExpandableSection(title = stringResource(R.string.prog_base_title)) {
                        BaselineToNowCard(plan, state.nativeLanguageHint)
                    }
                }
            }
            item {
                ExpandableSection(title = stringResource(R.string.progress_metric_pauses_title)) {
                    state.measuredPauseTrend?.let { MeasuredMetricCard(it) } ?: EmptyMetricCard(
                        stringResource(R.string.progress_metric_pauses_title),
                        stringResource(R.string.progress_track_record_speaking_practice_to_track)
                    )
                }
            }
            item {
                ExpandableSection(title = stringResource(R.string.progress_skill_ratings_title)) {
                    AiSkillsSection(stringResource(R.string.progress_communication_skills_rubric_bands), state.skills)
                }
            }
            item {
                ExpandableSection(title = stringResource(R.string.progress_activity_title)) { PracticeActivity(state) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
                    SecondaryButton(stringResource(R.string.progress_open_plan), onOpenPlan, Modifier.fillMaxWidth())
                    SecondaryButton(stringResource(R.string.how_open), onOpenHowItsGoing, Modifier.fillMaxWidth())
                }
            }
            recurringMistakeItems(state.recurringMistakes)
            insightsItems(state.insights)
        }
    }
}

/** Before the first finished baseline, with nothing recorded: what will appear and the one way to start. */
@Composable
private fun EmptyProgress(state: ProgressUiState, onOpenBaseline: () -> Unit, modifier: Modifier = Modifier) {
    EmptyStatePanel(
        title = stringResource(R.string.progress_empty_title),
        body = stringResource(R.string.progress_empty_body),
        modifier = modifier,
        whatYouWillSee = listOf(
            stringResource(R.string.progress_empty_see_important),
            stringResource(R.string.progress_empty_see_areas),
            stringResource(R.string.progress_empty_see_trends)
        ),
        actionLabel = stringResource(
            if (state.baseline.isInProgress) R.string.progress_continue_baseline else R.string.progress_start_baseline
        ),
        onAction = onOpenBaseline
    )
}

/** Item 1: the first open weakness of the plan, labelled with where it comes from. */
@Composable
private fun MostImportantCard(state: ProgressUiState, onOpenPlan: () -> Unit, onOpenBaseline: () -> Unit) {
    val item: WeaknessItem? = state.weaknessPlan?.open?.firstOrNull()
    VCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.progress_most_important).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        when {
            item != null -> {
                SourceLabel(item.measured)
                Text(
                    planItemTitle(item.key),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() }
                )
                val baseline = valueText(item.kind, item.baselineValue)
                Text(
                    item.current?.let { stringResource(R.string.prog_base_row, baseline, valueText(item.kind, it), targetText(item)) }
                        ?: stringResource(R.string.prog_base_row_nodata, baseline, targetText(item)),
                    style = MaterialTheme.typography.bodyMedium
                )
                PrimaryButton(stringResource(R.string.progress_open_plan), onOpenPlan)
            }
            state.weaknessPlan != null -> Text(stringResource(R.string.progress_nothing_open), style = MaterialTheme.typography.bodyLarge)
            else -> {
                Text(stringResource(R.string.progress_needs_baseline), style = MaterialTheme.typography.bodyLarge)
                PrimaryButton(
                    stringResource(if (state.baseline.isInProgress) R.string.progress_continue_baseline else R.string.progress_start_baseline),
                    onOpenBaseline
                )
            }
        }
    }
}

/** Item 2: the four areas (AI ratings) and the measured delivery figures, each labelled. */
@Composable
private fun SkillOverview(state: ProgressUiState, onOpenArea: (FocusArea) -> Unit, modifier: Modifier = Modifier) {
    VCard(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.progress_by_area),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        (state.overview?.combined as? CombinedProgress.Shown)?.let { combined ->
            SourceLabel(measured = false)
            val change = state.changes?.combined
            Text(
                stringResource(R.string.progress_overall_value, formatBand(combined.level)) +
                    (change?.let { " · " + stringResource(R.string.progress_change_week, formatBandChange(it)) } ?: ""),
                style = MaterialTheme.typography.titleSmall
            )
        }
        state.overview?.areas?.forEach { area ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AreaRow(area, state, onOpenArea)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        MeasuredRow(R.string.progress_track_speaking_pace, state.periodPace) {
            stringResource(R.string.wp_value_pace, it.roundToInt())
        }
        MeasuredRow(R.string.progress_track_filler_words, state.periodFillers) {
            stringResource(R.string.wp_value_fillers, "%.1f".format(it))
        }
        if (state.recentImprovements.isNotEmpty()) {
            Text(
                stringResource(R.string.progress_improving_list, state.recentImprovements.joinToString { it.name }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AreaRow(area: AreaProgress, state: ProgressUiState, onOpenArea: (FocusArea) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val sessions = state.reviewedSessionsInPeriod[area.area] ?: 0
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = VaagmiTokens.MinTouchTarget)
            .clickable(role = Role.Button) { onOpenArea(area.area) }
            .padding(vertical = VaagmiTokens.Space1)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)
    ) {
        Text(stringResource(area.area.titleRes), style = MaterialTheme.typography.titleSmall)
        val level = area.level
        if (level != null) {
            SourceLabel(measured = false)
            val change = state.changes?.byArea?.get(area.area)
            Text(
                stringResource(R.string.progress_area_value, formatBand(level)) + " · " +
                    (change?.let { stringResource(R.string.progress_change_week, formatBandChange(it)) }
                        ?: stringResource(R.string.progress_no_change)),
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            // Absence is explained: what a rating needs, and what there is so far (Hard Rule 6).
            Text(stringResource(R.string.progress_area_needs_reviews, area.sessionsAssessed), style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        Text(
            pluralStringResource(R.plurals.progress_reviewed_in_period, sessions, sessions),
            style = MaterialTheme.typography.bodySmall,
            color = muted
        )
        if (!area.enabled) Text(stringResource(R.string.progress_area_off), style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

/** The middle value of the period's recordings, so one unusual take does not stand for the period. */
@Composable
private fun MeasuredRow(titleRes: Int, values: List<Double>, format: @Composable (Double) -> String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall)
        if (values.isEmpty()) {
            Text(
                stringResource(R.string.progress_no_recordings_in_period),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            SourceLabel(measured = true)
            val sorted = values.sorted()
            val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
            Text(
                format(median) + " · " + pluralStringResource(R.plurals.progress_median_of, values.size, values.size),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** Item 3: measured values over the chosen period. AI ratings are not charted as lines. */
@Composable
private fun Trends(state: ProgressUiState, onSelect: (com.assistant.ui.components.Period) -> Unit, modifier: Modifier = Modifier) {
    VCard(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.progress_trends_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        PeriodSelector(state.period, onSelect)
        TrendBlock(
            R.string.progress_track_speaking_pace,
            state.periodPace,
            state.targets.paceMinWpm..state.targets.paceMaxWpm,
            decimals = 0
        )
        TrendBlock(
            R.string.progress_track_filler_words,
            state.periodFillers,
            0.0..state.targets.fillersMaxPer100Words,
            decimals = 1
        )
    }
}

@Composable
private fun TrendBlock(titleRes: Int, values: List<Double>, target: ClosedFloatingPointRange<Double>, decimals: Int) {
    Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall)
    SourceLabel(measured = true)
    if (values.isEmpty()) {
        Text(
            stringResource(R.string.progress_no_recordings_in_period),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        TrendChart(values, chartDescription(values.map { it.toFloat() }), target = target, decimals = decimals)
    }
}

/** What was done, not a measure of skill (decision 29). */
@Composable
private fun PracticeActivity(state: ProgressUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        Text(
            stringResource(R.string.progress_activity_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        PracticeStatsRow(state.practiceStats)
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.progress_total_drills_completed), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${state.totalExercisesCompleted}", style = MaterialTheme.typography.titleSmall)
        }
        if (state.totalExercisesCompleted >= 2) {
            Text(
                stringResource(R.string.progress_current_period_drills_previous_period, state.thisPeriodExercisesCount, state.previousPeriodExercisesCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.exerciseAttemptsByTitle.forEach { (title, count) ->
            Row(Modifier.fillMaxWidth()) {
                Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text(pluralStringResource(R.plurals.progress_times, count, count), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
