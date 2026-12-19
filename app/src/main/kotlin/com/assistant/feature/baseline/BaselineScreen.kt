package com.assistant.feature.baseline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.baseline.AiWeakness
import com.assistant.domain.baseline.BaselineReport
import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.baseline.BaselineTaskStatus
import com.assistant.domain.baseline.EarlyMeasures
import com.assistant.domain.baseline.MeasuredWeakness
import com.assistant.domain.baseline.MeasuredWeaknessKind
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.ui.asString
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.titleRes
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/**
 * The baseline (P3.1, PLAN.md Phase 3, D7): five spoken tasks, then a weakness list that keeps
 * measured values and AI opinion apart and ranks nothing until all five are done.
 */
@Composable
fun BaselineScreen(
    viewModel: BaselineViewModel,
    onNavigateBack: () -> Unit,
    onStartTask: (taskId: String) -> Unit,
    onOpenEvaluation: (recordingId: String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = { GradientTopBar(title = stringResource(R.string.baseline_title), onBack = onNavigateBack) }
    ) { innerPadding ->
        if (state.isLoading) {
            Column(Modifier.fillMaxSize().padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.baseline_intro), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.baseline_intro_review),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.errorMessage?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }

            if (state.progress.isInProgress) {
                Text(
                    stringResource(R.string.baseline_progress_left, state.progress.doneCount, state.tasks.size, state.progress.minutesLeft),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.baseline_resume_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.early?.let { EarlyMeasuresCard(it) }
            }
            if (!state.progress.isInProgress && state.progress.hasCompletedRound) {
                RepeatCard(isDue = state.isRepeatDue, onRepeat = { onStartTask(state.progress.nextTask!!.id) })
            }

            state.tasks.forEach { status ->
                TaskCard(
                    status = status,
                    // A finished round is only reviewed: redoing a task there would begin a repeat.
                    canRecord = state.progress.isInProgress || !state.progress.hasCompletedRound,
                    onStart = { onStartTask(status.task.id) },
                    onOpenEvaluation = { status.recordingId?.let(onOpenEvaluation) }
                )
            }

            val report = state.report
            if (report != null) {
                ReportSection(report, state.nativeLanguageHint)
            } else {
                Text(
                    stringResource(R.string.baseline_results_wait),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Provisional numbers from the tasks recorded so far: labelled as early and never ranked (Hard Rule 6). */
@Composable
private fun EarlyMeasuresCard(early: EarlyMeasures) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.baseline_early_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.baseline_early_desc, early.tasksMeasured, BaselineTasks.ALL.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(stringResource(R.string.baseline_early_pace, early.medianWpm.roundToInt()), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.baseline_early_fillers, String.format(java.util.Locale.US, "%.1f", early.medianFillersPer100Words)),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun RepeatCard(isDue: Boolean, onRepeat: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (isDue) R.string.baseline_repeat_due else R.string.baseline_repeat_later),
                style = MaterialTheme.typography.bodyMedium
            )
            if (isDue) {
                Button(onClick = onRepeat) { Text(stringResource(R.string.baseline_repeat_start)) }
            } else {
                OutlinedButton(onClick = onRepeat) { Text(stringResource(R.string.baseline_repeat_start)) }
            }
        }
    }
}

@Composable
private fun TaskCard(status: BaselineTaskStatus, canRecord: Boolean, onStart: () -> Unit, onOpenEvaluation: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(status.task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(status.task.prompt, style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.baseline_task_length, status.task.targetDurationSec),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(
                    when {
                        status.evaluated -> R.string.baseline_status_reviewed
                        status.done -> R.string.baseline_status_recorded
                        else -> R.string.baseline_status_todo
                    }
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!status.done) {
                    Button(onClick = onStart) { Text(stringResource(R.string.baseline_start)) }
                } else {
                    if (canRecord) OutlinedButton(onClick = onStart) { Text(stringResource(R.string.baseline_redo)) }
                    if (status.analysed) {
                        OutlinedButton(onClick = onOpenEvaluation) {
                            Text(stringResource(if (status.evaluated) R.string.baseline_view_review else R.string.baseline_get_review))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportSection(report: BaselineReport.Ready, hint: NativeLanguageHint?) {
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(report.completedAt))
    Text(
        stringResource(R.string.baseline_results_title, date),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp)
    )
    if (!report.isFullyReviewed) {
        // Measured results never wait for the slow AI reviews; say plainly what is still missing.
        Text(
            stringResource(R.string.baseline_incomplete, report.tasksEvaluated, BaselineTasks.ALL.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary
        )
    }

    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.baseline_measured_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.baseline_measured_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when {
                !report.measuredPossible -> Text(stringResource(R.string.baseline_measured_not_enough, report.recordingsMeasured))
                report.measured.isEmpty() -> Text(stringResource(R.string.baseline_measured_none))
                else -> report.measured.forEach { MeasuredRow(it) }
            }
        }
    }

    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.baseline_ai_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.baseline_ai_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when {
                !report.aiPossible -> Text(stringResource(R.string.baseline_ai_not_enough, report.tasksEvaluated))
                report.aiJudged.isEmpty() -> Text(stringResource(R.string.baseline_ai_none))
                else -> report.aiJudged.forEach { AiRow(it, hint?.takeIf { h -> it.dimensionKey in h.dimensionKeys }?.languageName) }
            }
        }
    }
    Text(
        stringResource(R.string.baseline_footer),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun MeasuredRow(weakness: MeasuredWeakness) {
    val value = weakness.value.roundToInt()
    val text = when (weakness.kind) {
        MeasuredWeaknessKind.FILLER_WORDS -> stringResource(R.string.baseline_weak_fillers, value, weakness.tasksCounted)
        MeasuredWeaknessKind.PACE_TOO_FAST -> stringResource(R.string.baseline_weak_fast, value, weakness.tasksCounted)
        MeasuredWeaknessKind.PACE_TOO_SLOW -> stringResource(R.string.baseline_weak_slow, value, weakness.tasksCounted)
    }
    WeaknessRow(
        title = text,
        areaRes = weakness.area.titleRes,
        confidenceRes = when (weakness.confidence) {
            MetricConfidence.LOW -> R.string.baseline_confidence_low
            MetricConfidence.MEDIUM -> R.string.baseline_confidence_medium
            MetricConfidence.HIGH -> R.string.baseline_confidence_high
        }
    )
}

@Composable
private fun AiRow(weakness: AiWeakness, nativeLanguage: String?) {
    val name = dimensionName(weakness.dimensionKey)
    WeaknessRow(
        tag = nativeLanguage?.let { stringResource(R.string.baseline_native_tag, it) },
        title = stringResource(R.string.baseline_weak_ai, name, String.format(java.util.Locale.US, "%.1f", weakness.meanBand), weakness.tasksScored),
        areaRes = weakness.area.titleRes,
        confidenceRes = when (weakness.confidence) {
            AssessmentConfidence.LOW -> R.string.baseline_confidence_low
            AssessmentConfidence.MEDIUM -> R.string.baseline_confidence_medium
            AssessmentConfidence.HIGH -> R.string.baseline_confidence_high
        }
    )
}

@Composable
private fun WeaknessRow(title: String, areaRes: Int, confidenceRes: Int, tag: String? = null) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            stringResource(R.string.baseline_weak_meta, stringResource(areaRes), stringResource(confidenceRes)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // A hypothesis from the language profile, never a verdict (P3.3, NL5).
        tag?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
    }
}

/** The rubric's own name for a dimension, so the screen never shows a raw key. */
private fun dimensionName(key: String): String =
    (BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics + com.assistant.domain.evaluation.StoryRubric.RUBRIC)
        .flatMap { it.dimensions }.firstOrNull { it.key == key }?.name
        ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
