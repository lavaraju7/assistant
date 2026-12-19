package com.assistant.feature.evaluation

import com.assistant.ui.asString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.ImprovedExample
import com.assistant.domain.evaluation.PackExercise
import com.assistant.domain.evaluation.ProblemItem
import com.assistant.domain.evaluation.StrengthItem
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.ui.components.ExpandableSection
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.titleRes

@Composable
fun EvaluationScreen(
    viewModel: EvaluationViewModel,
    onNavigateBack: () -> Unit,
    onPractise: (exerciseId: String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    EvaluationContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onStartEvaluation = { viewModel.startEvaluation() },
        onCancelEvaluation = { viewModel.cancelEvaluation() },
        onRetryEvaluation = { viewModel.retryEvaluation() },
        onFeedback = viewModel::submitFeedback,
        onPractise = onPractise
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EvaluationContent(
    uiState: EvaluationUiState,
    onNavigateBack: () -> Unit,
    onStartEvaluation: () -> Unit,
    onCancelEvaluation: () -> Unit,
    onRetryEvaluation: () -> Unit,
    onFeedback: (EvidenceQuality) -> Unit = {},
    onPractise: (exerciseId: String) -> Unit = {}
) {
    val transcript = uiState.userAnswer
    val listState = rememberLazyListState()
    var transcriptOpen by rememberSaveable { mutableStateOf(false) }
    var focusedQuote by rememberSaveable { mutableStateOf<String?>(null) }
    var scrollRequest by remember { mutableStateOf<String?>(null) }
    var transcriptLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val requester = remember { BringIntoViewRequester() }
    val links = remember(transcript) {
        transcript.takeIf { it.isNotBlank() }?.let { text ->
            TranscriptLinks(
                matches = { quote -> com.assistant.domain.evaluation.EvidenceMatcher.find(text, quote) != null },
                show = { quote ->
                    transcriptOpen = true
                    focusedQuote = quote
                    scrollRequest = quote
                }
            )
        }
    }
    // Tapping a quote opens the transcript and brings that passage into view (PLAN.md U3d). The
    // transcript is the last item, so it can be reached without knowing how many sections precede it.
    LaunchedEffect(scrollRequest) {
        val quote = scrollRequest ?: return@LaunchedEffect
        listState.animateScrollToItem(maxOf(listState.layoutInfo.totalItemsCount - 1, 0))
        val layout = snapshotFlow { transcriptLayout }.filterNotNull().first()
        com.assistant.domain.evaluation.EvidenceMatcher.find(transcript, quote)?.let { span ->
            val top = layout.getBoundingBox(span.start).top
            val bottom = layout.getBoundingBox((span.end - 1).coerceAtLeast(span.start)).bottom
            requester.bringIntoView(Rect(0f, top, layout.size.width.toFloat(), bottom))
        }
        scrollRequest = null
    }
    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.evaluation_title),
                subtitle = uiState.activePackName.ifBlank { null },
                brush = com.assistant.ui.theme.AssistantGradients.accent,
                onBack = onNavigateBack,
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. The AI feedback steps while they run, and which one failed afterwards (PLAN.md U2b).
            val stages = uiState.stages
            if (stages != null && (uiState.isLoading || stages.failedStage != null)) {
                item {
                    com.assistant.ui.components.ProcessingStagesCard(
                        title = stringResource(R.string.stage_feedback_title),
                        progress = stages,
                        detail = uiState.tokensGenerated.takeIf { it > 0 && stages.current == com.assistant.domain.common.ProcessingStage.WRITING_FEEDBACK }
                            ?.let { stringResource(R.string.stage_feedback_progress, it) },
                        onCancel = onCancelEvaluation.takeIf { uiState.isLoading }
                    )
                }
            }

            // 2. Error Card
            if (uiState.errorMessage != null) {
                item {
                    EvaluationErrorCard(
                        errorMessage = if (uiState.errorIsInvalidOutput) stringResource(R.string.evaluation_invalid_output) else uiState.errorMessage.asString(),
                        // Which step failed and what is kept (PLAN.md U2c, UX redesign 3.5).
                        failedStep = uiState.stages?.failedStage?.let { stringResource(com.assistant.ui.components.stageLabel(it)) },
                        keptNote = stringResource(
                            if (uiState.recordingId.isNullOrBlank()) R.string.evaluation_kept_message else R.string.evaluation_kept_recording
                        ),
                        onRetry = onRetryEvaluation
                    )
                }
            }

            // 3. Evaluation Content
            uiState.assessment?.let { assessment ->
                val takeaway = com.assistant.domain.evaluation.Takeaways.of(assessment.report)
                takeaway.summary?.let { summary ->
                    item { FeedbackHeadline(summary) }
                }
                if (takeaway.strengths.isNotEmpty() || takeaway.priority != null ||
                    uiState.recommendedExercise != null || uiState.practiseAgainExerciseId != null
                ) {
                    item {
                        TakeawayCard(
                            takeaway = takeaway,
                            nextExercise = uiState.recommendedExercise,
                            practiseAgainExerciseId = uiState.practiseAgainExerciseId,
                            onPractise = onPractise
                        )
                    }
                }

                if (assessment.answerMode == com.assistant.domain.evaluation.AnswerMode.TEXT) {
                    item { TextAnswerNote() }
                }

                uiState.comparison?.let { comparison ->
                    if (comparison.isWorthShowing()) {
                        item(key = "compare") { CompareSection(comparison) }
                    }
                }

                // Details by area (PLAN.md U3c): folded away so the takeaway stays first.
                val groups = com.assistant.domain.evaluation.DimensionAreas.group(
                    assessment.report.dimensions.filter { it.key !in assessment.report.notAssessable }
                )
                val spokenMeasures = uiState.measured.takeIf { assessment.answerMode == com.assistant.domain.evaluation.AnswerMode.SPOKEN }
                val deliveryArea = com.assistant.domain.common.FocusArea.DELIVERY
                val byArea = groups.byArea.toMap()
                val areas = com.assistant.domain.common.FocusArea.entries
                    .filter { it in byArea || (it == deliveryArea && spokenMeasures != null) }
                    .map { it to byArea[it].orEmpty() }
                items(areas, key = { "area-${it.first.name}" }) { (area, dims) ->
                    AreaSection(
                        title = stringResource(area.titleRes),
                        dimensions = dims,
                        measured = spokenMeasures.takeIf { area == deliveryArea },
                        links = links
                    )
                }
                if (groups.other.isNotEmpty()) {
                    item(key = "area-other") {
                        AreaSection(title = stringResource(R.string.area_other), dimensions = groups.other, measured = null, links = links)
                    }
                }

                if (assessment.report.notAssessable.isNotEmpty()) {
                    item {
                        NotAssessableCard(keys = assessment.report.notAssessable)
                    }
                }

                if (assessment.report.strengths.isNotEmpty()) {
                    item {
                        StrengthsCard(strengths = assessment.report.strengths, links = links)
                    }
                }

                if (assessment.report.problems.isNotEmpty()) {
                    item {
                        ProblemsCard(problems = assessment.report.problems, links = links)
                    }
                }

                assessment.report.improvedExample?.let { improvedExample ->
                    item {
                        ImprovedExampleCard(example = improvedExample)
                    }
                }

                // Assessment Feedback (M8 Task 7 / F10.4)
                item {
                    AssessmentFeedbackCard(
                        quality = uiState.feedbackQuality,
                        onFeedback = onFeedback
                    )
                }

                item {
                    ProvenanceCard(assessment = assessment)
                }

                // Last on purpose: a tapped quote scrolls to the end of the list (LaunchedEffect above).
                if (transcript.isNotBlank()) {
                    item(key = "transcript") {
                        TranscriptSection(
                            transcript = transcript,
                            quotes = evidenceQuotes(assessment.report),
                            focusedQuote = focusedQuote,
                            expanded = transcriptOpen,
                            onExpandedChange = { transcriptOpen = it },
                            requester = requester,
                            onLayout = { transcriptLayout = it }
                        )
                    }
                }
            }

            // 4. Empty State with Start Button if no evaluation yet and not loading
            if (uiState.assessment == null && !uiState.isLoading && uiState.errorMessage == null) {
                item {
                    EmptyEvaluationCard(
                        userAnswer = uiState.userAnswer,
                        onStart = onStartEvaluation
                    )
                }
            }

        }
    }
}

@Composable
private fun EvaluationErrorCard(
    errorMessage: String,
    failedStep: String?,
    keptNote: String,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = failedStep?.let { stringResource(R.string.evaluation_failed_step, it) }
                        ?: stringResource(R.string.evaluation_unavailable_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )

            Text(
                text = keptNote,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )

            Button(
                onClick = onRetry,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(stringResource(R.string.evaluation_btn_retry))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvenanceCard(assessment: AssessmentRecord) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.evaluation_provenance_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                val confidenceText = when (assessment.confidence) {
                    AssessmentConfidence.LOW -> "LOW CONFIDENCE"
                    AssessmentConfidence.MEDIUM -> "MEDIUM CONFIDENCE"
                    AssessmentConfidence.HIGH -> "HIGH CONFIDENCE"
                }
                SuggestionChip(
                    onClick = {},
                    label = { Text(confidenceText, fontWeight = FontWeight.SemiBold) }
                )
            }

            val explanation = when (assessment.confidence) {
                AssessmentConfidence.LOW -> stringResource(R.string.evaluation_confidence_low_explanation)
                AssessmentConfidence.MEDIUM -> stringResource(R.string.evaluation_confidence_medium_explanation)
                AssessmentConfidence.HIGH -> stringResource(R.string.evaluation_high_agreement_across_repeated_evaluations)
            }
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.evaluation_model_label, assessment.modelId),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.evaluation_rubric_label, assessment.rubricId, assessment.rubricVersion),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotAssessableCard(keys: List<String>) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.evaluation_not_assessable_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.evaluation_not_assessable_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keys.forEach { key ->
                    SuggestionChip(
                        onClick = {},
                        label = { Text(key.replace("_", " ")) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StrengthsCard(strengths: List<StrengthItem>, links: TranscriptLinks?) {
    ExpandableSection(
        title = stringResource(R.string.evaluation_strengths_title),
        summary = pluralStringResource(R.plurals.evaluation_points_count, strengths.size, strengths.size),
        badge = { AiOpinionBadge() }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            strengths.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = item.point, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (item.evidence.isNotBlank()) {
                            Text(
                                text = "\"${item.evidence}\"",
                                style = MaterialTheme.typography.bodySmall,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.primary
                            )
                            ShowInTranscript(item.evidence, links)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProblemsCard(problems: List<ProblemItem>, links: TranscriptLinks?) {
    ExpandableSection(
        title = stringResource(R.string.evaluation_problems_title),
        summary = pluralStringResource(R.plurals.evaluation_points_count, problems.size, problems.size),
        badge = { AiOpinionBadge() }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            problems.forEach { prob ->
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(text = prob.point, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (prob.evidence.isNotBlank()) {
                        Text(
                            text = "\"${prob.evidence}\"",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 28.dp)
                        )
                        Box(modifier = Modifier.padding(start = 20.dp)) { ShowInTranscript(prob.evidence, links) }
                    }
                    Text(
                        text = stringResource(R.string.evaluation_impact_label, prob.impact),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 28.dp)
                    )
                    Text(
                        text = stringResource(R.string.evaluation_suggestion_label, prob.suggestion),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ImprovedExampleCard(example: ImprovedExample) {
    ExpandableSection(
        title = stringResource(R.string.evaluation_improved_example_title),
        badge = { AiOpinionBadge() }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

            Text(
                text = stringResource(R.string.evaluation_targeted_rewrite_of_a_single),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.evaluation_original_passage),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "\"${example.original}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.evaluation_improved_passage),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "\"${example.improved}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

/**
 * The takeaway (PLAN.md U3b): up to two strengths, one priority, the next exercise and a way to
 * try the same exercise again. Picked by [com.assistant.domain.evaluation.Takeaways] from the
 * validated report, and labelled as the AI's opinion; the rest of the report follows below.
 */
@Composable
private fun TakeawayCard(
    takeaway: com.assistant.domain.evaluation.Takeaway,
    nextExercise: PackExercise?,
    practiseAgainExerciseId: String?,
    onPractise: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.takeaway_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                SuggestionChip(
                    onClick = {},
                    label = { Text(stringResource(R.string.evaluation_ai_opinion_badge)) },
                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                )
            }
            takeaway.strengths.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.takeaway_strength),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(text = item.point, style = MaterialTheme.typography.bodyMedium)
                }
            }
            takeaway.priority?.let { problem ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.takeaway_priority),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(text = problem.point, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = stringResource(R.string.evaluation_suggestion_label, problem.suggestion),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            nextExercise?.let { exercise ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.takeaway_next),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = exercise.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = stringResource(R.string.evaluation_exercise_duration, exercise.durationSec),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = exercise.prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Button(
                            onClick = { onPractise(exercise.id) },
                            modifier = Modifier.align(Alignment.End)
                        ) { Text(stringResource(R.string.takeaway_start)) }
                    }
                }
            }
            practiseAgainExerciseId?.let { id ->
                OutlinedButton(onClick = { onPractise(id) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.takeaway_practise_again))
                }
            }
        }
    }
}

@Composable
private fun EmptyEvaluationCard(
    userAnswer: String,
    onStart: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.evaluation_ready_to_evaluate),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            if (userAnswer.isNotBlank()) {
                Text(
                    text = stringResource(R.string.evaluation_transcript_preview, if (userAnswer.length > 150) userAnswer.take(150) + "…" else userAnswer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.evaluation_btn_start))
            }
        }
    }
}

@Composable
fun AssessmentFeedbackCard(
    quality: EvidenceQuality,
    onFeedback: (EvidenceQuality) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.evaluation_was_this_evaluation_accurate),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val statusText = when (quality) {
                    EvidenceQuality.POSITIVE -> stringResource(R.string.evaluation_marked_helpful_recorded_as_positive)
                    EvidenceQuality.NEGATIVE -> stringResource(R.string.evaluation_marked_inaccurate_recorded_as_negative)
                    EvidenceQuality.UNRATED -> stringResource(R.string.evaluation_your_rating_calibrates_memory_and)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        onFeedback(
                            if (quality == EvidenceQuality.POSITIVE) EvidenceQuality.UNRATED else EvidenceQuality.POSITIVE
                        )
                    }
                ) {
                    Icon(
                        imageVector = if (quality == EvidenceQuality.POSITIVE) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = stringResource(R.string.evaluation_feedback_helpful),
                        tint = if (quality == EvidenceQuality.POSITIVE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = {
                        onFeedback(
                            if (quality == EvidenceQuality.NEGATIVE) EvidenceQuality.UNRATED else EvidenceQuality.NEGATIVE
                        )
                    }
                ) {
                    Icon(
                        imageVector = if (quality == EvidenceQuality.NEGATIVE) Icons.Default.ThumbDown else Icons.Outlined.ThumbDown,
                        contentDescription = stringResource(R.string.evaluation_feedback_inaccurate),
                        tint = if (quality == EvidenceQuality.NEGATIVE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun dimensionName(key: String): String = key.replace("_", " ").replaceFirstChar { it.uppercase() }

/** Session feedback headline (M11 Task 7, SPEC.md S4, S9): mean AI rating ring and a fixed verdict. */
@Composable
private fun FeedbackHeadline(summary: com.assistant.domain.evaluation.FeedbackSummary) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            com.assistant.ui.components.BandRing(
                label = stringResource(R.string.feedback_ai_rating),
                level = summary.meanBand,
                modifier = Modifier.width(170.dp),
                size = 112.dp
            )
            Text(
                text = stringResource(
                    when (summary.verdict) {
                        com.assistant.domain.evaluation.FeedbackVerdict.STRONG -> R.string.feedback_verdict_strong
                        com.assistant.domain.evaluation.FeedbackVerdict.SOLID -> R.string.feedback_verdict_solid
                        com.assistant.domain.evaluation.FeedbackVerdict.DEVELOPING -> R.string.feedback_verdict_developing
                        com.assistant.domain.evaluation.FeedbackVerdict.EARLY -> R.string.feedback_verdict_early
                    },
                    dimensionName(summary.topDimensionKey)
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                text = stringResource(R.string.feedback_based_on, summary.scoredDimensions),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The "AI opinion" label: ratings and notes from the model are marked wherever they appear. */
@Composable
private fun AiOpinionBadge() {
    SuggestionChip(
        onClick = {},
        label = { Text(stringResource(R.string.evaluation_ai_opinion_badge)) },
        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    )
}

/**
 * One area of the report (PLAN.md U3c): a band bar per AI-rated dimension, labelled as AI opinion.
 * Tapping a row shows the model's rationale and the quoted evidence it was checked against. For
 * delivery, [measured] values come from the recording and are shown first and apart from the AI
 * ratings (Hard Rule 5).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AreaSection(
    title: String,
    dimensions: List<DimensionScore>,
    measured: com.assistant.domain.evaluation.SpeechFactsContext?,
    links: TranscriptLinks?
) {
    var opened by androidx.compose.runtime.saveable.rememberSaveable(title) { androidx.compose.runtime.mutableStateOf(setOf<String>()) }
    ExpandableSection(
        title = title,
        summary = dimensions.takeIf { it.isNotEmpty() }?.joinToString(", ") { dimensionName(it.key) },
        badge = if (dimensions.isNotEmpty()) ({ AiOpinionBadge() }) else null
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (measured != null) {
                Text(
                    text = stringResource(R.string.evaluation_measured_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(text = stringResource(R.string.evaluation_measured_pace, measured.wpm.toInt()), style = MaterialTheme.typography.bodyMedium)
                Text(text = stringResource(R.string.evaluation_measured_pauses, measured.pauseCount), style = MaterialTheme.typography.bodyMedium)
                Text(text = stringResource(R.string.evaluation_measured_fillers, measured.fillerCount), style = MaterialTheme.typography.bodyMedium)
                if (dimensions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.evaluation_no_ai_delivery),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (dimensions.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.feedback_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            dimensions.forEach { dim ->
                val isOpen = dim.key in opened
                com.assistant.ui.components.BandBar(
                    label = dimensionName(dim.key),
                    level = dim.band.toDouble(),
                    onClick = { opened = if (isOpen) opened - dim.key else opened + dim.key }
                )
                if (isOpen) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (dim.rationale.isNotBlank()) {
                            Text(text = dim.rationale, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (dim.evidence.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                dim.evidence.forEach { quote ->
                                    val matched = links?.matches?.invoke(quote) == true
                                    OutlinedCard(onClick = { if (matched) links?.show?.invoke(quote) }, enabled = matched) {
                                        Text(
                                            text = "\"$quote\"",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontStyle = FontStyle.Italic,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A chat message is rated on its words only (PLAN.md U2a): the user is told so, not left to guess. */
@Composable
private fun TextAnswerNote() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Text(
            text = stringResource(R.string.evaluation_text_answer_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}

/** What a quoted passage can do: whether it is in the transcript, and showing it there. */
private class TranscriptLinks(val matches: (String) -> Boolean, val show: (String) -> Unit)

@Composable
private fun ShowInTranscript(quote: String, links: TranscriptLinks?) {
    if (links != null && quote.isNotBlank() && links.matches(quote)) {
        TextButton(onClick = { links.show(quote) }) { Text(stringResource(R.string.transcript_show)) }
    }
}

/** Every passage the AI quoted, from ratings, strengths and focus points. */
private fun evidenceQuotes(report: com.assistant.domain.evaluation.EvaluationReport): List<String> =
    (report.dimensions.flatMap { it.evidence } + report.strengths.map { it.evidence } + report.problems.map { it.evidence })
        .filter { it.isNotBlank() }
        .distinct()

/**
 * The answer as the user said it (PLAN.md U3d). Passages the AI quoted are highlighted only where
 * they match the words exactly; the one just tapped is marked more strongly. The words are the user's
 * own and selectable; the AI's notes elsewhere carry the AI-opinion label.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TranscriptSection(
    transcript: String,
    quotes: List<String>,
    focusedQuote: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    requester: BringIntoViewRequester,
    onLayout: (TextLayoutResult?) -> Unit
) {
    val highlights = remember(transcript, quotes) { com.assistant.domain.evaluation.EvidenceMatcher.highlights(transcript, quotes) }
    val focus = remember(transcript, focusedQuote) { focusedQuote?.let { com.assistant.domain.evaluation.EvidenceMatcher.find(transcript, it) } }
    val highlightColor = MaterialTheme.colorScheme.secondaryContainer
    val focusColor = MaterialTheme.colorScheme.tertiaryContainer
    val text = remember(transcript, highlights, focus, highlightColor, focusColor) {
        buildAnnotatedString {
            append(transcript)
            highlights.forEach { addStyle(SpanStyle(background = highlightColor), it.start, it.end) }
            focus?.let { addStyle(SpanStyle(background = focusColor, fontWeight = FontWeight.Bold), it.start, it.end) }
        }
    }
    ExpandableSection(
        title = stringResource(R.string.transcript_title),
        summary = stringResource(R.string.transcript_summary),
        expanded = expanded,
        onExpandedChange = onExpandedChange
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (highlights.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.transcript_legend),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DisposableEffect(Unit) { onDispose { onLayout(null) } }
            SelectionContainer {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    onTextLayout = onLayout,
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(requester)
                )
            }
        }
    }
}

/** Nothing to say when there is no earlier attempt or the recording is not an exercise: no empty box. */
private fun com.assistant.domain.attempt.AttemptComparison.isWorthShowing(): Boolean = when (this) {
    is com.assistant.domain.attempt.AttemptComparison.Comparable -> true
    is com.assistant.domain.attempt.AttemptComparison.Refused ->
        reason != com.assistant.domain.attempt.NotComparable.NO_PREVIOUS &&
            reason != com.assistant.domain.attempt.NotComparable.NOT_AN_EXERCISE
}

/**
 * "Compare with last time" (PLAN.md U3e): this attempt beside the previous one at the same exercise,
 * measured values first and the AI's bands after, labelled. It describes and never judges, and it
 * changes no skill (Hard Rule 6). Attempts that cannot be compared say why.
 */
@Composable
private fun CompareSection(comparison: com.assistant.domain.attempt.AttemptComparison) {
    ExpandableSection(
        title = stringResource(R.string.compare_title),
        summary = stringResource(R.string.compare_summary)
    ) {
        when (comparison) {
            is com.assistant.domain.attempt.AttemptComparison.Refused -> Text(
                text = stringResource(compareRefusalText(comparison.reason)),
                style = MaterialTheme.typography.bodyMedium
            )
            is com.assistant.domain.attempt.AttemptComparison.Comparable -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.evaluation_measured_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                comparison.measured.forEach { change ->
                    Text(
                        text = stringResource(
                            R.string.compare_row,
                            stringResource(measureLabel(change.measure)),
                            formatMeasure(change.measure, change.previous),
                            formatMeasure(change.measure, change.current),
                            stringResource(directionLabel(change.direction))
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (comparison.lowConfidence) {
                    Text(
                        text = stringResource(R.string.compare_low_confidence),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (comparison.aiChanges.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.compare_ai_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        AiOpinionBadge()
                    }
                    comparison.aiChanges.forEach { change ->
                        Text(
                            text = stringResource(R.string.compare_band_row, dimensionName(change.dimension), change.previous, change.current),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.compare_no_score_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun formatMeasure(measure: com.assistant.domain.attempt.Measure, value: Double): String = when (measure) {
    com.assistant.domain.attempt.Measure.PACE -> stringResource(R.string.compare_unit_wpm, value.toInt())
    com.assistant.domain.attempt.Measure.FILLERS -> stringResource(R.string.compare_unit_fillers, value)
    com.assistant.domain.attempt.Measure.PAUSES -> stringResource(R.string.compare_unit_pauses, value)
    com.assistant.domain.attempt.Measure.DURATION -> stringResource(R.string.compare_unit_seconds, value.toInt())
}

private fun measureLabel(measure: com.assistant.domain.attempt.Measure): Int = when (measure) {
    com.assistant.domain.attempt.Measure.PACE -> R.string.compare_measure_pace
    com.assistant.domain.attempt.Measure.FILLERS -> R.string.compare_measure_fillers
    com.assistant.domain.attempt.Measure.PAUSES -> R.string.compare_measure_pauses
    com.assistant.domain.attempt.Measure.DURATION -> R.string.compare_measure_length
}

private fun directionLabel(direction: com.assistant.domain.attempt.Direction): Int = when (direction) {
    com.assistant.domain.attempt.Direction.LOWER -> R.string.compare_lower
    com.assistant.domain.attempt.Direction.SAME -> R.string.compare_same
    com.assistant.domain.attempt.Direction.HIGHER -> R.string.compare_higher
}

private fun compareRefusalText(reason: com.assistant.domain.attempt.NotComparable): Int = when (reason) {
    com.assistant.domain.attempt.NotComparable.NO_PREVIOUS -> R.string.compare_no_previous
    com.assistant.domain.attempt.NotComparable.NOT_AN_EXERCISE -> R.string.compare_no_previous
    com.assistant.domain.attempt.NotComparable.DIFFERENT_EXERCISE -> R.string.compare_different_exercise
    com.assistant.domain.attempt.NotComparable.NO_TRANSCRIPT -> R.string.compare_no_transcript
    com.assistant.domain.attempt.NotComparable.TOO_SHORT -> R.string.compare_too_short
    com.assistant.domain.attempt.NotComparable.NO_MEASURES -> R.string.compare_no_measures
}
