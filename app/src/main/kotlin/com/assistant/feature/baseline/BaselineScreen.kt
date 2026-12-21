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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.SecondaryButton
import com.assistant.ui.components.SourceLabel
import com.assistant.ui.components.Step
import com.assistant.ui.components.StepStatus
import com.assistant.ui.components.TaskSteps
import com.assistant.ui.components.VCard
import com.assistant.ui.components.ScreenTopBar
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
        topBar = { ScreenTopBar(title = stringResource(R.string.baseline_title), onBack = onNavigateBack) }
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
            state.errorMessage?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }

            val progress = state.progress
            val next = progress.nextTask
            when {
                progress.isInProgress -> {
                    TaskSteps(taskSteps(state.tasks))
                    Text(
                        stringResource(R.string.baseline_progress_left, progress.doneCount, state.tasks.size, progress.minutesLeft),
                        style = MaterialTheme.typography.titleSmall
                    )
                    next?.let { task ->
                        PrimaryButton(
                            stringResource(R.string.baseline_record_next, BaselineTasks.ALL.indexOf(task) + 1, task.targetDurationSec),
                            { onStartTask(task.id) },
                            Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        stringResource(R.string.baseline_resume_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.early?.let { EarlyMeasuresCard(it) }
                }
                !progress.hasCompletedRound -> IntroCard(progress.minutesLeft, onStart = next?.let { task -> { onStartTask(task.id) } })
                else -> {
                    state.report?.let { ReportSection(it, state.nativeLanguageHint) }
                    RepeatCard(isDue = state.isRepeatDue, onRepeat = { next?.let { onStartTask(it.id) } })
                }
            }

            state.tasks.forEach { status ->
                TaskCard(
                    status = status,
                    // A finished round is only reviewed: redoing a task there would begin a repeat.
                    canRecord = progress.isInProgress,
                    onRecord = { onStartTask(status.task.id) },
                    onOpenEvaluation = { status.recordingId?.let(onOpenEvaluation) }
                )
            }

            if (state.report == null) {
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

/** The five tasks as progress bars: done, the one to record next, and the rest. */
private fun taskSteps(tasks: List<BaselineTaskStatus>): List<Step> {
    val nextIndex = tasks.indexOfFirst { !it.done }
    return tasks.mapIndexed { i, status ->
        Step(
            status.task.title,
            when {
                status.done -> StepStatus.DONE
                i == nextIndex -> StepStatus.CURRENT
                else -> StepStatus.TO_DO
            }
        )
    }
}

/** Before anything is recorded: what the tasks are, how long they take, and what comes out. */
@Composable
private fun IntroCard(minutes: Int, onStart: (() -> Unit)?) {
    VCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.baseline_intro_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Text(stringResource(R.string.baseline_intro), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.baseline_intro_time, minutes), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.baseline_intro_results), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.baseline_intro_review),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (onStart != null) PrimaryButton(stringResource(R.string.baseline_start_first), onStart, Modifier.fillMaxWidth())
    }
}

/** Provisional numbers from the tasks recorded so far: labelled as early and never ranked (Hard Rule 6). */
@Composable
private fun EarlyMeasuresCard(early: EarlyMeasures) {
    VCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SourceLabel(measured = true)
            Text(stringResource(R.string.baseline_early_title), style = MaterialTheme.typography.titleSmall)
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
    VCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(if (isDue) R.string.baseline_repeat_due else R.string.baseline_repeat_later),
            style = MaterialTheme.typography.bodyMedium
        )
        if (isDue) {
            PrimaryButton(stringResource(R.string.baseline_repeat_start), onRepeat)
        } else {
            SecondaryButton(stringResource(R.string.baseline_repeat_start), onRepeat)
        }
    }
}

/** One task. Recording the next task is the screen's primary action, so the card's own are secondary. */
@Composable
private fun TaskCard(status: BaselineTaskStatus, canRecord: Boolean, onRecord: () -> Unit, onOpenEvaluation: () -> Unit) {
    VCard(Modifier.fillMaxWidth()) {
        Text(status.task.title, style = MaterialTheme.typography.titleSmall)
        Text(status.task.prompt, style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.baseline_task_length, status.task.targetDurationSec) + " · " + stringResource(
                when {
                    status.evaluated -> R.string.baseline_status_reviewed
                    status.done -> R.string.baseline_status_recorded
                    else -> R.string.baseline_status_todo
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (status.done) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canRecord) SecondaryButton(stringResource(R.string.baseline_redo), onRecord)
                if (status.analysed) {
                    SecondaryButton(
                        stringResource(if (status.evaluated) R.string.baseline_view_review else R.string.baseline_get_review),
                        onOpenEvaluation
                    )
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
        modifier = Modifier.padding(top = 8.dp).semantics { heading() }
    )
    if (!report.isFullyReviewed) {
        // Measured results never wait for the slow AI reviews; say plainly what is still missing.
        Text(
            stringResource(R.string.baseline_incomplete, report.tasksEvaluated, BaselineTasks.ALL.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    VCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SourceLabel(measured = true)
            Text(stringResource(R.string.baseline_measured_title), style = MaterialTheme.typography.titleSmall)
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

    VCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SourceLabel(measured = false)
            Text(stringResource(R.string.baseline_ai_title), style = MaterialTheme.typography.titleSmall)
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
