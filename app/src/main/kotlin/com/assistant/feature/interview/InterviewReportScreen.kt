package com.assistant.feature.interview

import com.assistant.ui.asString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.assistant.R
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InterviewReportScreen(
    viewModel: InterviewReportViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.interview_report_interview_report),
                brush = com.assistant.ui.theme.AssistantGradients.accent,
                onBack = onNavigateBack,
            )
        }
    ) { innerPadding ->
        when {
            uiState.isLoading -> Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).readableContentWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) { CircularProgressIndicator() }

            uiState.errorMessage != null -> Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).readableContentWidth().padding(16.dp)
            ) { Text(uiState.errorMessage!!.asString(), color = MaterialTheme.colorScheme.error) }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).readableContentWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item { SummaryCard(uiState) }
                uiState.questionReports.forEachIndexed { i, report ->
                    val stageNumber = report.stageNumber
                    if (stageNumber != null && stageNumber != uiState.questionReports.getOrNull(i - 1)?.stageNumber) {
                        item(key = "stage-$stageNumber") {
                            Text(
                                stringResource(R.string.interview_report_stage, stageNumber, report.stageTitle.orEmpty()),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    item(key = "q-${report.index}") {
                    QuestionReportCard(
                        report = report,
                        feedbackMap = uiState.feedbackByAssessmentId,
                        onFeedback = viewModel::submitFeedback
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(uiState: InterviewReportUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(uiState.topic, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                (uiState.loopTitle ?: "${uiState.mode.name.lowercase().replaceFirstChar { it.uppercase() }} interview") +
                    " · ${uiState.questionReports.size} questions",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                AverageScoreColumn(stringResource(R.string.profile_content), uiState.averageContentBand)
                AverageScoreColumn(stringResource(R.string.progress_tab_communication), uiState.averageCommunicationBand)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.interview_report_these_are_ai_generated_opinions),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AverageScoreColumn(label: String, average: Double?) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(
            average?.let { "%.1f / 5".format(it) } ?: stringResource(R.string.interview_report_no_data),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun QuestionReportCard(
    report: QuestionReport,
    feedbackMap: Map<String, EvidenceQuality>,
    onFeedback: (String, EvidenceQuality) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.interview_report_question, report.index + 1), style = MaterialTheme.typography.labelMedium)
            Text(report.questionText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            report.speech?.let { speech ->
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.interview_report_speech, speech.wordsPerMinute, speech.fillers, speech.longPauses),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))

            AssessmentColumn(
                title = stringResource(R.string.interview_report_content_correctness_depth_trade_offs),
                assessment = report.contentAssessment,
                feedback = report.contentAssessment?.let { feedbackMap[it.id] } ?: EvidenceQuality.UNRATED,
                onFeedback = onFeedback
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            AssessmentColumn(
                title = stringResource(R.string.interview_report_communication_clarity_structure),
                assessment = report.communicationAssessment,
                feedback = report.communicationAssessment?.let { feedbackMap[it.id] } ?: EvidenceQuality.UNRATED,
                onFeedback = onFeedback
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssessmentColumn(
    title: String,
    assessment: AssessmentRecord?,
    feedback: EvidenceQuality = EvidenceQuality.UNRATED,
    onFeedback: (String, EvidenceQuality) -> Unit = { _, _ -> }
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            assessment?.let {
                Text(
                    it.confidence.name.lowercase().replaceFirstChar { c -> c.uppercase() } + " confidence",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (assessment == null) {
            // Not stored either because scoring hasn't run yet or because it ran and failed
            // validation twice (E5, decision 15) - this screen can't tell which, so it says
            // neither "pending" nor "failed" as fact.
            Text(stringResource(R.string.interview_report_no_score_available_for_this), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }

        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            assessment.report.dimensions.forEach { dim ->
                AssistChip(onClick = {}, label = { Text("${dim.key}: ${dim.band}/5") })
            }
            assessment.report.notAssessable.forEach { key ->
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.interview_report_not_assessable, key)) })
            }
        }

        if (assessment.report.problems.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            assessment.report.problems.forEach { problem ->
                Text("• ${problem.point}", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (assessment.report.strengths.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            assessment.report.strengths.forEach { strength ->
                Text("✓ ${strength.point}", style = MaterialTheme.typography.bodySmall)
            }
        }

        // Assessment Feedback (M8 Task 7 / F10.4)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.interview_report_helpful_score), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = {
                    onFeedback(
                        assessment.id,
                        if (feedback == EvidenceQuality.POSITIVE) EvidenceQuality.UNRATED else EvidenceQuality.POSITIVE
                    )
                }
            ) {
                Icon(
                    imageVector = if (feedback == EvidenceQuality.POSITIVE) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp,
                    contentDescription = stringResource(R.string.interview_report_helpful),
                    tint = if (feedback == EvidenceQuality.POSITIVE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = {
                    onFeedback(
                        assessment.id,
                        if (feedback == EvidenceQuality.NEGATIVE) EvidenceQuality.UNRATED else EvidenceQuality.NEGATIVE
                    )
                }
            ) {
                Icon(
                    imageVector = if (feedback == EvidenceQuality.NEGATIVE) Icons.Default.ThumbDown else Icons.Outlined.ThumbDown,
                    contentDescription = stringResource(R.string.interview_report_inaccurate),
                    tint = if (feedback == EvidenceQuality.NEGATIVE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
