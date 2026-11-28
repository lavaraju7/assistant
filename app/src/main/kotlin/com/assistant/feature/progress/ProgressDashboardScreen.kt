package com.assistant.feature.progress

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
import androidx.compose.runtime.collectAsState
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
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = "Progress Dashboard",
                onBack = onNavigateBack,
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
            // =========================================================================
            // PART 1: MEASURED SPEECH METRICS (Hard Rule 5: Plain, Objective)
            // =========================================================================
            item {
                SectionHeader(
                    title = "Measured Speech Metrics",
                    tag = "OBJECTIVE METRICS",
                    tagColor = MaterialTheme.colorScheme.primary,
                    description = "Acoustically computed directly from your recordings. No AI opinion is involved."
                )
            }

            // Pace Trend Card
            item {
                if (uiState.measuredPaceTrend != null) {
                    MeasuredMetricCard(trend = uiState.measuredPaceTrend!!)
                } else {
                    EmptyMetricCard(title = "Speech Pace", description = "Record speaking practice to measure pace trend.")
                }
            }

            // Pause Trend Card
            item {
                if (uiState.measuredPauseTrend != null) {
                    MeasuredMetricCard(trend = uiState.measuredPauseTrend!!)
                } else {
                    EmptyMetricCard(title = "Pause Frequency", description = "Record speaking practice to track pause frequency.")
                }
            }

            // Filler Trend Card
            item {
                if (uiState.measuredFillerTrend != null) {
                    MeasuredMetricCard(trend = uiState.measuredFillerTrend!!)
                } else {
                    EmptyMetricCard(title = "Filler Word Rate", description = "Record speaking practice to track filler word reduction.")
                }
            }

            // =========================================================================
            // PART 2: AI-EVALUATED SKILLS (Hard Rule 5: Subjective Model Opinion)
            // Visually distinct with tinted container, warning/info badge, dashed charts
            // =========================================================================
            item {
                SectionHeader(
                    title = "Communication & Interview Rubrics",
                    tag = "AI MODEL OPINIONS",
                    tagColor = MaterialTheme.colorScheme.tertiary,
                    description = "Evaluated by local LLM against rubric bands (1.0 to 5.0). Subject to model variability."
                )
            }

            item {
                AiSkillsSection(
                    title = "Communication Skills (Rubric Bands)",
                    skills = uiState.communicationSkills
                )
            }

            item {
                AiSkillsSection(
                    title = "Interview Content Skills (Rubric Bands)",
                    skills = uiState.interviewSkills
                )
            }

            // =========================================================================
            // PART 3: RECURRING WEAKNESSES
            // =========================================================================
            item {
                SectionHeader(
                    title = "Recurring Weaknesses",
                    tag = "PATTERN RECOGNITION",
                    tagColor = MaterialTheme.colorScheme.secondary,
                    description = "Mistakes confirmed across multiple sessions. Suppressed if rejected by user."
                )
            }

            if (uiState.recurringMistakes.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "No recurring weaknesses detected or active.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.recurringMistakes, key = { it.id }) { mistake ->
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
                                        text = "Target skill: ${it.replace('_', ' ')}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // PART 4: EXERCISE COMPLETION
            // =========================================================================
            item {
                SectionHeader(
                    title = "Exercise & Practice Completion",
                    tag = "PRACTICE STATS",
                    tagColor = MaterialTheme.colorScheme.primary,
                    description = "Completed drills and practice progress over time."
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
                                text = "Total Drills Completed",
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
                                text = "Current period: ${uiState.thisPeriodExercisesCount} drills  •  Previous period: ${uiState.previousPeriodExercisesCount} drills",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (uiState.exerciseAttemptsByTitle.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Breakdown by Exercise:",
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
                                    Text(text = "$count time${if (count > 1) "s" else ""}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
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
private fun MeasuredMetricCard(trend: MeasuredTrend) {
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
                    Text(text = trend.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "Measured",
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
                            text = "This period: ${String.format("%.1f", comp.thisPeriodAvg)} ${trend.unit}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Previous: ${String.format("%.1f", comp.previousPeriodAvg)} ${trend.unit}",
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
                val p90Part = if (baseline.p90 != null) " • P90 ${String.format("%.1f", baseline.p90)}" else ""
                Text(
                    text = "Baseline (≥5 sessions): Median ${String.format("%.1f", baseline.median)} • IQR ${String.format("%.1f", baseline.iqr)}$p90Part",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EmptyMetricCard(title: String, description: String) {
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
private fun AiSkillsSection(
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
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                        text = "AI Opinion (1.0-5.0)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (skills.isEmpty()) {
                Text(
                    text = "No assessments recorded yet.",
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
                                    label = { Text("Not enough data (${skill.observationCount} obs)", style = MaterialTheme.typography.labelSmall) },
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
            contentDescription = "Improving",
            tint = Color(0xFF2E7D32),
            modifier = Modifier.size(16.dp)
        )
        SkillTrend.REGRESSING -> Icon(
            Icons.Default.TrendingDown,
            contentDescription = "Regressing",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(16.dp)
        )
        SkillTrend.STABLE -> Icon(
            Icons.Default.TrendingFlat,
            contentDescription = "Stable",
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
