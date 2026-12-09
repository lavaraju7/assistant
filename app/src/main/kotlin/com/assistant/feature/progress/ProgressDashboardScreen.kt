package com.assistant.feature.progress

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingFlat
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.speech.metrics.MetricBaseline
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressDashboardScreen(
    viewModel: ProgressViewModel,
    modifier: Modifier = Modifier,
    onOpenTrack: (com.assistant.domain.common.LearningTrack) -> Unit = {},
    onOpenPlan: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                // A bottom-bar tab: no back arrow (found on device, M11 Task 11).
                title = androidx.compose.ui.res.stringResource(com.assistant.R.string.progress_title),
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .readableContentWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                com.assistant.ui.components.SegmentedTabs(
                    options = listOf(
                        stringResource(R.string.progress_tab_overview),
                        stringResource(R.string.progress_tab_communication),
                        stringResource(R.string.progress_tab_interview)
                    ),
                    selectedIndex = uiState.selectedTab.ordinal,
                    onSelect = { viewModel.selectTab(ProgressTab.entries[it]) }
                )
            }

            when (uiState.selectedTab) {
                ProgressTab.OVERVIEW -> {
            // =========================================================================
            // OVERVIEW (SPEC.md S1): overall rating and its 7-day change, activity, tracks, improvement
            // =========================================================================
            item { OverviewHeader(uiState) }
            item { TrackBars(uiState) }
            item { RecentImprovement(uiState) }
            item {
                androidx.compose.material3.OutlinedButton(onClick = onOpenPlan, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.progress_open_plan))
                }
            }
            insightsItems(uiState.insights)

            // =========================================================================
            // PART 0: PRACTICE ACTIVITY (decision 29): what was done, not a skill measure
            // =========================================================================
            item {
                SectionHeader(
                    title = stringResource(com.assistant.R.string.progress_activity_title),
                    tag = stringResource(com.assistant.R.string.progress_activity_tag),
                    tagColor = MaterialTheme.colorScheme.secondary,
                    description = stringResource(com.assistant.R.string.progress_activity_desc)
                )
            }
            item {
                com.assistant.ui.components.PracticeStatsRow(uiState.practiceStats)
            }

            // =========================================================================
            // PART 4: EXERCISE COMPLETION
            // =========================================================================
            item {
                SectionHeader(
                    title = stringResource(R.string.progress_exercise_practice_completion),
                    tag = "PRACTICE STATS",
                    tagColor = MaterialTheme.colorScheme.primary,
                    description = stringResource(R.string.progress_completed_drills_and_practice_progress)
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.progress_total_drills_completed),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${uiState.totalExercisesCompleted}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (uiState.totalExercisesCompleted >= 2) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.progress_current_period_drills_previous_period, uiState.thisPeriodExercisesCount, uiState.previousPeriodExercisesCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (uiState.exerciseAttemptsByTitle.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.progress_breakdown_by_exercise),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            uiState.exerciseAttemptsByTitle.forEach { (title, count) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = title, style = MaterialTheme.typography.bodySmall)
                                    Text(text = pluralStringResource(R.plurals.progress_times, count, count), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

                }
                ProgressTab.COMMUNICATION -> {
            item {
                androidx.compose.material3.OutlinedButton(
                    onClick = { onOpenTrack(com.assistant.domain.common.LearningTrack.COMMUNICATION) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.track_open_communication)) }
            }
            // =========================================================================
            // PART 1: MEASURED SPEECH METRICS (Hard Rule 5: Plain, Objective)
            // =========================================================================
            item {
                SectionHeader(
                    title = stringResource(R.string.progress_measured_speech_metrics),
                    tag = "OBJECTIVE METRICS",
                    tagColor = MaterialTheme.colorScheme.primary,
                    description = stringResource(R.string.progress_acoustically_computed_directly_from_your)
                )
            }

            // Pace Trend Card
            item {
                if (uiState.measuredPaceTrend != null) {
                    MeasuredMetricCard(trend = uiState.measuredPaceTrend!!)
                } else {
                    EmptyMetricCard(title = stringResource(R.string.progress_metric_pace_title), description = stringResource(R.string.progress_track_record_speaking_practice_to_measure))
                }
            }

            // Pause Trend Card
            item {
                if (uiState.measuredPauseTrend != null) {
                    MeasuredMetricCard(trend = uiState.measuredPauseTrend!!)
                } else {
                    EmptyMetricCard(title = stringResource(R.string.progress_metric_pauses_title), description = stringResource(R.string.progress_track_record_speaking_practice_to_track))
                }
            }

            // Filler Trend Card
            item {
                if (uiState.measuredFillerTrend != null) {
                    MeasuredMetricCard(trend = uiState.measuredFillerTrend!!)
                } else {
                    EmptyMetricCard(title = stringResource(R.string.progress_metric_fillers_title), description = stringResource(R.string.progress_track_record_speaking_practice_to_track_2))
                }
            }

            item {
                SectionHeader(
                    title = stringResource(R.string.track_ai_title),
                    tag = "AI MODEL OPINIONS",
                    tagColor = MaterialTheme.colorScheme.tertiary,
                    description = stringResource(R.string.progress_evaluated_by_local_llm_against)
                )
            }
            item {
                AiSkillsSection(
                    title = stringResource(R.string.progress_communication_skills_rubric_bands),
                    skills = uiState.communicationSkills
                )
            }
            recurringMistakeItems(uiState.communicationMistakes)
                }
                ProgressTab.INTERVIEW -> {
            item {
                androidx.compose.material3.OutlinedButton(
                    onClick = { onOpenTrack(com.assistant.domain.common.LearningTrack.INTERVIEW) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.track_open_interview)) }
            }
            item { InterviewModes(uiState) }
            item {
                SectionHeader(
                    title = stringResource(R.string.track_ai_title),
                    tag = "AI MODEL OPINIONS",
                    tagColor = MaterialTheme.colorScheme.tertiary,
                    description = stringResource(R.string.progress_evaluated_by_local_llm_against)
                )
            }
            item {
                AiSkillsSection(
                    title = stringResource(R.string.progress_interview_content_skills_rubric_bands),
                    skills = uiState.interviewSkills
                )
            }
            recurringMistakeItems(uiState.interviewMistakes)
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
internal fun SectionHeader(
    title: String,
    tag: String,
    tagColor: Color,
    description: String
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // The title wraps; the tag keeps its one line (it broke mid-word on a phone, 2026-12-06).
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f, fill = false)
            )
            Surface(
                color = tagColor.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = tag,
                    color = tagColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun MeasuredMetricCard(trend: MeasuredTrend) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(trend.metric.titleRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.insights_label_measured),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Plain Line Chart (Objective Measured Metric)
            LineChart(
                points = trend.points,
                lineColor = MaterialTheme.colorScheme.primary,
                isDashed = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Period Comparison: this period vs previous period
            trend.comparison?.let { comp ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.progress_this_period_value, String.format("%.1f", comp.thisPeriodAvg), stringResource(trend.metric.unitRes)),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.progress_previous_period_value, String.format("%.1f", comp.previousPeriodAvg), stringResource(trend.metric.unitRes)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val changeText = if (comp.percentChange >= 0) "+${String.format("%.1f", comp.percentChange)}%" else "${String.format("%.1f", comp.percentChange)}%"
                    val changeColor = if (comp.isImproving) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                    Text(
                        text = changeText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = changeColor
                    )
                }
            }

            // Baseline if available
            val baseline = trend.currentBaseline
            if (baseline != null) {
                Spacer(modifier = Modifier.height(8.dp))
                val p90Part = if (baseline.p90 != null) stringResource(R.string.progress_baseline_p90, String.format("%.1f", baseline.p90)) else ""
                Text(
                    text = stringResource(R.string.progress_baseline_summary, String.format("%.1f", baseline.median), String.format("%.1f", baseline.iqr), p90Part),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun EmptyMetricCard(title: String, description: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun AiSkillsSection(
    title: String,
    skills: List<AiSkillHistory>
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.progress_ai_opinion_1_0_5),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (skills.isEmpty()) {
                Text(
                    text = stringResource(R.string.progress_no_assessments_recorded_yet),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                skills.forEach { item ->
                    val skill = item.skill
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = skill.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            if (skill.isProvisional || skill.level == null) {
                                SuggestionChip(
                                    onClick = {},
                                    label = { Text(stringResource(R.string.progress_not_enough_data_obs, skill.observationCount), style = MaterialTheme.typography.labelSmall) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${String.format("%.1f", skill.level)} / 5.0 (±${String.format("%.1f", skill.spread)})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    TrendIcon(skill.trend)
                                }
                            }
                        }

                        // Observation trend line for this skill if multiple observations exist
                        if (item.points.size >= 2) {
                            Spacer(modifier = Modifier.height(6.dp))
                            LineChart(
                                points = item.points,
                                lineColor = MaterialTheme.colorScheme.tertiary,
                                isDashed = true, // Dashed to visually distinguish AI opinions from measured lines
                                minVal = 1.0f,
                                maxVal = 5.0f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(60.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendIcon(trend: SkillTrend) {
    when (trend) {
        SkillTrend.IMPROVING -> Icon(
            Icons.Default.TrendingUp,
            contentDescription = stringResource(R.string.progress_improving),
            tint = Color(0xFF2E7D32),
            modifier = Modifier.size(16.dp)
        )
        SkillTrend.REGRESSING -> Icon(
            Icons.Default.TrendingDown,
            contentDescription = stringResource(R.string.profile_regressing),
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(16.dp)
        )
        SkillTrend.STABLE -> Icon(
            Icons.Default.TrendingFlat,
            contentDescription = stringResource(R.string.profile_stable),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        SkillTrend.INSUFFICIENT_DATA -> Unit
    }
}

@Composable
fun LineChart(
    points: List<MetricPoint>,
    lineColor: Color,
    isDashed: Boolean = false,
    minVal: Float? = null,
    maxVal: Float? = null,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return

    val actualMin = minVal ?: (points.minOf { it.value } * 0.9f)
    val actualMax = maxVal ?: (points.maxOf { it.value } * 1.1f).coerceAtLeast(actualMin + 0.1f)
    val range = (actualMax - actualMin).coerceAtLeast(0.001f)

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val padding = 16f
            val chartW = width - padding * 2
            val chartH = height - padding * 2

            // Background horizontal grid lines (top, mid, bottom)
            val gridColor = Color.LightGray.copy(alpha = 0.5f)
            val gridEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            drawLine(gridColor, Offset(padding, padding), Offset(width - padding, padding), pathEffect = gridEffect)
            drawLine(gridColor, Offset(padding, padding + chartH / 2), Offset(width - padding, padding + chartH / 2), pathEffect = gridEffect)
            drawLine(gridColor, Offset(padding, height - padding), Offset(width - padding, height - padding), pathEffect = gridEffect)

            if (points.size == 1) {
                // Single point
                val cx = padding + chartW / 2
                val cy = padding + chartH * (1f - (points[0].value - actualMin) / range)
                drawCircle(lineColor, radius = 6f, center = Offset(cx, cy))
                return@Canvas
            }

            // Draw line
            val path = Path()
            val stepX = chartW / (points.size - 1)

            val pointOffsets = mutableListOf<Offset>()

            for (i in points.indices) {
                val x = padding + i * stepX
                val normalizedY = ((points[i].value - actualMin) / range).coerceIn(0f, 1f)
                val y = padding + chartH * (1f - normalizedY)
                val off = Offset(x, y)
                pointOffsets.add(off)

                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            val stroke = if (isDashed) {
                Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f))
            } else {
                Stroke(width = 3f)
            }

            drawPath(path, color = lineColor, style = stroke)

            // Draw dots at points
            for (off in pointOffsets) {
                drawCircle(Color.White, radius = 5f, center = off)
                drawCircle(lineColor, radius = 4f, center = off)
            }
        }
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.recurringMistakeItems(
    mistakes: List<com.assistant.domain.learning.MemoryItem>
) {
    // =========================================================================
    // PART 3: RECURRING WEAKNESSES
    // =========================================================================
    item {
        SectionHeader(
            title = stringResource(R.string.progress_recurring_weaknesses),
            tag = "PATTERN RECOGNITION",
            tagColor = MaterialTheme.colorScheme.secondary,
            description = stringResource(R.string.progress_mistakes_confirmed_across_multiple_sessions)
        )
    }

    if (mistakes.isEmpty()) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Text(
                    text = stringResource(R.string.progress_no_recurring_weaknesses_detected_or),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    } else {
        items(mistakes, key = { it.id }) { mistake ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = mistake.content,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        mistake.skillId?.let {
                            Text(
                                text = stringResource(R.string.progress_target_skill, it.replace('_', ' ')),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun OverviewHeader(state: ProgressUiState) {
    val combined = state.overview?.combined as? com.assistant.domain.learning.CombinedProgress.Shown
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.progress_overall_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.assistant.ui.components.BandRing(
                label = stringResource(R.string.home_progress_overall),
                level = combined?.level,
                modifier = Modifier.width(150.dp),
                size = 96.dp
            )
            Spacer(Modifier.width(16.dp))
            Column {
                val change = state.changes?.combined
                Text(
                    text = change?.let { stringResource(R.string.progress_change_week, com.assistant.ui.components.formatBandChange(it)) }
                        ?: stringResource(R.string.progress_no_change),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (combined?.isProvisional == true) {
                    Text(stringResource(R.string.home_progress_provisional), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(R.string.progress_ai_rule), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TrackBars(state: ProgressUiState) {
    val overview = state.overview ?: return
    Column {
        Text(stringResource(R.string.progress_by_track), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        for ((track, change) in listOf(overview.communication to state.changes?.communication, overview.interview to state.changes?.interview)) {
            com.assistant.ui.components.BandBar(
                label = stringResource(
                    if (track.track == com.assistant.domain.common.LearningTrack.COMMUNICATION) R.string.priorities_track_communication
                    else R.string.priorities_track_interview
                ),
                level = track.level,
                sessionCount = track.sessionsAssessed.takeIf { track.hasData },
                change = change
            )
            if (!track.enabled) {
                Text(stringResource(R.string.progress_track_off), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RecentImprovement(state: ProgressUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.progress_recent_improvement), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (state.recentImprovements.isEmpty()) {
            Text(stringResource(R.string.progress_recent_none), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (skill in state.recentImprovements) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.changes?.bySkill?.get(skill.id)?.let { com.assistant.ui.components.formatBandChange(it) }
                        ?: stringResource(R.string.progress_improving),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color(0xFF4CAF50),
                    modifier = Modifier.width(110.dp)
                )
                Text(skill.name, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun InterviewModes(state: ProgressUiState) {
    val modes = state.overview?.interviewByMode ?: return
    Column {
        Text(stringResource(R.string.progress_by_mode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        for (mode in modes) {
            com.assistant.ui.components.BandBar(
                label = stringResource(
                    when (mode.mode) {
                        com.assistant.domain.interview.InterviewMode.TECHNICAL -> R.string.mode_technical
                        com.assistant.domain.interview.InterviewMode.BEHAVIOURAL -> R.string.mode_behavioural
                        com.assistant.domain.interview.InterviewMode.SCENARIO -> R.string.mode_scenario
                    }
                ),
                level = mode.level,
                sessionCount = mode.sessionsAssessed.takeIf { mode.level != null }
            )
        }
    }
}
