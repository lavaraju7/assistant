package com.assistant.feature.progress

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.LearningTrack
import com.assistant.domain.learning.TrackProgress
import com.assistant.ui.components.BandBar
import com.assistant.ui.components.BandRing
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.MeasuredValueRow
import com.assistant.ui.components.SegmentedTabs
import com.assistant.ui.components.formatBandChange
import com.assistant.ui.components.readableContentWidth
import java.util.Locale

/**
 * One track's progress (M11 Task 5, SPEC.md S2): Overview, Skills and Trends.
 *
 * Skills keeps measured values (real units) and AI ratings (1–5 bands) in separate sections and
 * never mixes them (Hard Rule 5). Interview has no measured section: its speech is measured in
 * Speaking practice and shown under Communication.
 */
@Composable
fun TrackProgressScreen(
    track: LearningTrack,
    viewModel: ProgressViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isCommunication = track == LearningTrack.COMMUNICATION

    Scaffold(
        topBar = {
            GradientTopBar(
                title = stringResource(if (isCommunication) R.string.track_title_communication else R.string.track_title_interview),
                onBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Column(Modifier.fillMaxSize().padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.padding(32.dp))
            }
            return@Scaffold
        }
        val progress = state.overview?.let { if (isCommunication) it.communication else it.interview }
        val trackChange = state.changes?.let { if (isCommunication) it.communication else it.interview }
        val aiSkills = if (isCommunication) state.communicationSkills else state.interviewSkills
        val mistakes = if (isCommunication) state.communicationMistakes else state.interviewMistakes

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(Modifier.height(12.dp))
                SegmentedTabs(
                    options = listOf(
                        stringResource(R.string.track_tab_overview),
                        stringResource(R.string.track_tab_skills),
                        stringResource(R.string.track_tab_trends)
                    ),
                    selectedIndex = state.selectedTrackTab.ordinal,
                    onSelect = { viewModel.selectTrackTab(TrackTab.entries[it]) }
                )
            }

            when (state.selectedTrackTab) {
                TrackTab.OVERVIEW -> {
                    item {
                        TrackOverviewHeader(
                            label = stringResource(if (isCommunication) R.string.priorities_track_communication else R.string.priorities_track_interview),
                            progress = progress,
                            change = trackChange
                        )
                    }
                    if (!isCommunication) {
                        item {
                            Column {
                                Text(stringResource(R.string.progress_by_mode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                for (mode in state.overview?.interviewByMode.orEmpty()) {
                                    BandBar(
                                        label = stringResource(modeTitle(mode.mode)),
                                        level = mode.level,
                                        sessionCount = mode.sessionsAssessed.takeIf { mode.level != null }
                                    )
                                }
                            }
                        }
                    }
                    recurringMistakeItems(mistakes)
                }

                TrackTab.SKILLS -> {
                    if (isCommunication) {
                        item {
                            SectionHeader(
                                title = stringResource(R.string.track_measured_title),
                                tag = "OBJECTIVE METRICS",
                                tagColor = MaterialTheme.colorScheme.primary,
                                description = stringResource(R.string.track_measured_desc)
                            )
                        }
                        item {
                            Column {
                                MeasuredSummary(state.measuredPaceTrend, stringResource(R.string.progress_track_speaking_pace))
                                MeasuredSummary(state.measuredPauseTrend, stringResource(R.string.analytics_tab_pauses))
                                MeasuredSummary(state.measuredFillerTrend, stringResource(R.string.progress_track_filler_words))
                            }
                        }
                    }
                    item {
                        SectionHeader(
                            title = stringResource(R.string.track_ai_title),
                            tag = "AI MODEL OPINIONS",
                            tagColor = MaterialTheme.colorScheme.tertiary,
                            description = stringResource(R.string.track_ai_desc)
                        )
                    }
                    item {
                        Column {
                            if (aiSkills.isEmpty()) {
                                Text(stringResource(R.string.track_no_skills), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            for (history in aiSkills) {
                                val skill = history.skill
                                BandBar(
                                    label = skill.name,
                                    level = if (skill.isProvisional) null else skill.level,
                                    sessionCount = skill.sessionCount,
                                    change = state.changes?.bySkill?.get(skill.id)
                                )
                            }
                        }
                    }
                }

                TrackTab.TRENDS -> {
                    if (isCommunication) {
                        item { state.measuredPaceTrend?.let { MeasuredMetricCard(it) } ?: EmptyMetricCard(stringResource(R.string.progress_metric_pace_title), stringResource(R.string.progress_track_record_speaking_practice_to_measure)) }
                        item { state.measuredPauseTrend?.let { MeasuredMetricCard(it) } ?: EmptyMetricCard(stringResource(R.string.progress_metric_pauses_title), stringResource(R.string.progress_track_record_speaking_practice_to_track)) }
                        item { state.measuredFillerTrend?.let { MeasuredMetricCard(it) } ?: EmptyMetricCard(stringResource(R.string.progress_metric_fillers_title), stringResource(R.string.progress_track_record_speaking_practice_to_track_2)) }
                    }
                    item {
                        AiSkillsSection(
                            title = if (isCommunication) "Communication Skills (Rubric Bands)" else "Interview Content Skills (Rubric Bands)",
                            skills = aiSkills
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun TrackOverviewHeader(label: String, progress: TrackProgress?, change: Double?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BandRing(
            label = label,
            level = progress?.level,
            modifier = Modifier.width(150.dp),
            size = 96.dp
        )
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = change?.let { stringResource(R.string.progress_change_week, formatBandChange(it)) }
                    ?: stringResource(R.string.progress_no_change),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            progress?.takeIf { it.hasData }?.let {
                Text(androidx.compose.ui.res.pluralStringResource(R.plurals.home_progress_sessions, it.sessionsAssessed, it.sessionsAssessed), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text((progress?.activitiesCompleted ?: 0).let { n -> androidx.compose.ui.res.pluralStringResource(R.plurals.track_activities, n, n) }, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Latest measured value with its unit, and this-period vs previous-period averages. */
@Composable
private fun MeasuredSummary(trend: MeasuredTrend?, label: String) {
    val comparison = trend?.comparison
    val unit = trend?.let { stringResource(it.metric.unitRes) }.orEmpty()
    MeasuredValueRow(
        label = label,
        value = trend?.points?.lastOrNull()?.label?.let { "$it $unit" },
        trend = comparison?.let {
            stringResource(
                R.string.track_measured_compare,
                String.format(Locale.getDefault(), "%.1f %s", it.thisPeriodAvg, unit),
                String.format(Locale.getDefault(), "%.1f %s", it.previousPeriodAvg, unit)
            )
        }
    )
}

private fun modeTitle(mode: com.assistant.domain.interview.InterviewMode): Int = when (mode) {
    com.assistant.domain.interview.InterviewMode.TECHNICAL -> R.string.mode_technical
    com.assistant.domain.interview.InterviewMode.BEHAVIOURAL -> R.string.mode_behavioural
    com.assistant.domain.interview.InterviewMode.SCENARIO -> R.string.mode_scenario
}
