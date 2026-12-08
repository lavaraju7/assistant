package com.assistant.feature.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.learning.adaptive.LearningInsights
import com.assistant.domain.learning.adaptive.SlipMetric
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.learning.adaptive.contextKey
import com.assistant.ui.components.formatBand

/**
 * Progress "Insights" (P2.4 Task 10): weak spots by situation, recent slips, topics to work on,
 * difficulty range and drill effects. Every group says whether it is measured or an AI opinion,
 * and every line says how much history it rests on (Hard Rule 5, SPEC AL1–AL5).
 */
fun LazyListScope.insightsItems(insights: LearningInsights?) {
    item {
        SectionHeader(
            title = stringResource(R.string.insights_title),
            tag = stringResource(R.string.insights_tag),
            tagColor = MaterialTheme.colorScheme.tertiary,
            description = stringResource(R.string.insights_desc)
        )
    }
    if (insights == null || insights.isEmpty) {
        item { Muted(stringResource(R.string.insights_empty)) }
        return
    }
    if (insights.contextWeaknesses.isNotEmpty()) {
        item {
            InsightCard(stringResource(R.string.insights_context_title), stringResource(R.string.insights_label_ai)) {
                insights.contextWeaknesses.forEach { weak ->
                    Line(stringResource(
                        R.string.insights_context_line, weak.skillName, formatBand(weak.contextMean), situationName(weak.context.key),
                        formatBand(weak.elsewhereMean), weak.contextSessions
                    ))
                }
            }
        }
    }
    if (insights.slips.aiJudged.isNotEmpty()) {
        item {
            InsightCard(stringResource(R.string.insights_slips_ai_title), stringResource(R.string.insights_label_ai)) {
                insights.slips.aiJudged.forEach { slip ->
                    Line(stringResource(R.string.insights_slip_ai_line, slip.skillName, formatBand(slip.recentMean), formatBand(slip.earlierMean)))
                }
            }
        }
    }
    if (insights.slips.measured.isNotEmpty()) {
        item {
            InsightCard(stringResource(R.string.insights_slips_measured_title), stringResource(R.string.insights_label_measured)) {
                insights.slips.measured.forEach { slip ->
                    val name = stringResource(
                        when (slip.metric) {
                            SlipMetric.FILLERS_PER_100_WORDS -> R.string.insights_metric_fillers
                            SlipMetric.PAUSES_PER_MINUTE -> R.string.insights_metric_pauses
                        }
                    )
                    Line(stringResource(
                        R.string.insights_slip_measured_line, name, formatBand(slip.recentMedian),
                        formatBand(slip.earlierUpperQuartile), slip.earlierRecordings
                    ))
                }
            }
        }
    }
    if (insights.weakTopics.isNotEmpty()) {
        item {
            InsightCard(stringResource(R.string.insights_topics_title), stringResource(R.string.insights_label_ai)) {
                insights.weakTopics.forEach { topic ->
                    Line(stringResource(R.string.insights_topic_line, topic.name, formatBand(topic.level ?: 0.0), topic.sessionCount))
                }
            }
        }
    }
    val range = insights.difficultyRange
    if (range.byDifficulty.isNotEmpty()) {
        item {
            InsightCard(stringResource(R.string.insights_difficulty_title), stringResource(R.string.insights_label_ai)) {
                Line(
                    range.highestHolding?.let { stringResource(R.string.insights_difficulty_holding, difficultyName(it)) }
                        ?: stringResource(R.string.insights_difficulty_none)
                )
                InterviewDifficulty.entries.forEach { level ->
                    range.byDifficulty[level]?.let { stats ->
                        Line(stringResource(
                            R.string.insights_difficulty_line, difficultyName(level), formatBand(stats.meanBand), stats.answers, stats.interviews
                        ))
                    }
                }
            }
        }
    }
    if (insights.drillEffects.isNotEmpty()) {
        item {
            InsightCard(stringResource(R.string.insights_drills_title), stringResource(R.string.insights_label_association)) {
                insights.drillEffects.forEach { effect ->
                    val title = PracticeActivityCatalog.byId(effect.activityId)?.title ?: effect.activityId
                    Line(stringResource(
                        R.string.insights_drill_line, title, formatBand(effect.beforeMean), effect.beforeCount,
                        formatBand(effect.sinceMean), effect.sinceCount, effect.attempts
                    ))
                }
                Muted(stringResource(R.string.insights_drills_note))
            }
        }
    }
}

/** The situation in words: the matching activity's title, e.g. "Behavioural interview". */
private fun situationName(key: String): String =
    PracticeActivityCatalog.ALL.firstOrNull { it.contextKey == key }?.title ?: key.substringAfter(':').replace('_', ' ')

@Composable
private fun difficultyName(level: InterviewDifficulty): String = stringResource(
    when (level) {
        InterviewDifficulty.EASY -> R.string.insights_difficulty_easy
        InterviewDifficulty.MEDIUM -> R.string.insights_difficulty_medium
        InterviewDifficulty.HARD -> R.string.insights_difficulty_hard
    }
)

@Composable
private fun InsightCard(title: String, label: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            content()
        }
    }
}

@Composable
private fun Line(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
