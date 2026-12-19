package com.assistant.feature.lens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.lens.ConfidenceReason
import com.assistant.domain.lens.LensFinding
import com.assistant.domain.lens.LensItem
import com.assistant.domain.lens.PossibleInfluence
import com.assistant.domain.lens.TendencyCheck
import com.assistant.domain.lens.TendencyStatus
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.ui.asString
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.readableContentWidth
import java.util.Locale
import kotlin.math.roundToInt

/**
 * "Your English and <language>" (PLAN.md P3.3, NL5; SPEC.md CC8–CC9). Each tendency shows what
 * the app could check in four parts: a possible influence, the evidence observed, a confidence
 * with its reason, and a suggested exercise (decision 118). Never a verdict on how the user sounds.
 */
@Composable
fun LensScreen(
    viewModel: LensViewModel,
    onNavigateBack: () -> Unit,
    onPractise: (exerciseId: String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            GradientTopBar(
                title = state.languageName?.let { stringResource(R.string.lens_title, it) } ?: stringResource(R.string.lens_title_fallback),
                onBack = onNavigateBack
            )
        }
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
            val report = state.report
            if (report == null) {
                if (state.errorMessage == null) Text(stringResource(R.string.lens_off), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(report.profile.about, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.lens_rules),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            state.findings.forEach { finding -> TendencyCard(finding, onPractise) }
            Text(
                stringResource(R.string.lens_footer, report.profile.version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TendencyCard(finding: LensFinding, onPractise: (String) -> Unit) {
    val item = finding.item
    val tendency = item.tendency
    var showSources by rememberSaveable(tendency.id) { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tendency.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(kindLabel(item)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(tendency.description, style = MaterialTheme.typography.bodyMedium)
            Text(tendency.whyItMatters, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Part(R.string.lens_part_influence, stringResource(influenceRes(finding.influence)))
            Part(R.string.lens_part_evidence, evidenceText(item))
            Part(R.string.lens_part_confidence, confidenceText(finding))
            Part(R.string.lens_part_exercise, finding.suggestedExercise)
            finding.readAloudId?.let { id ->
                OutlinedButton(onClick = { onPractise(id) }) { Text(stringResource(R.string.lens_read_aloud)) }
            }
            TextButton(onClick = { showSources = !showSources }) {
                Text(stringResource(if (showSources) R.string.lens_sources_hide else R.string.lens_sources_show))
            }
            if (showSources) {
                tendency.sources.forEach { source ->
                    Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** One labelled part of a finding, so the four parts never run together. */
@Composable
private fun Part(labelRes: Int, text: String) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun influenceRes(influence: PossibleInfluence): Int = when (influence) {
    PossibleInfluence.POSSIBLE -> R.string.lens_influence_possible
    PossibleInfluence.NOT_INDICATED -> R.string.lens_influence_not_indicated
    PossibleInfluence.NOT_JUDGED -> R.string.lens_influence_not_judged
    PossibleInfluence.UNKNOWN -> R.string.lens_influence_unknown
}

@Composable
private fun confidenceText(finding: LensFinding): String {
    val level = finding.confidence ?: return stringResource(R.string.lens_confidence_none)
    return when (finding.confidenceReason) {
        ConfidenceReason.UNVALIDATED_PROXY -> stringResource(R.string.lens_confidence_proxy)
        ConfidenceReason.AI_OPINION -> stringResource(R.string.lens_confidence_ai)
        ConfidenceReason.MEASUREMENT_QUALITY -> stringResource(R.string.lens_confidence_measured, stringResource(confidenceRes(level)))
        ConfidenceReason.NO_EVIDENCE -> stringResource(R.string.lens_confidence_none)
    }
}

/** Measured, AI opinion or explained only: the kind of evidence is always named (Hard Rule 5). */
private fun kindLabel(item: LensItem): Int = when (item.tendency.check) {
    TendencyCheck.RHYTHM, TendencyCheck.READ_ALOUD -> R.string.lens_kind_measured
    TendencyCheck.AI_LANGUAGE -> R.string.lens_kind_ai
    TendencyCheck.EXPLAINED_ONLY -> R.string.lens_kind_explained
}

@Composable
private fun evidenceText(item: LensItem): String =
    when (val status = item.status) {
        is TendencyStatus.RhythmChecked -> buildString {
            append(
                stringResource(
                    R.string.lens_rhythm_value,
                    status.recordings,
                    status.medianNpvi.roundToInt(),
                    status.medianVowelPercent.roundToInt(),
                    stringResource(confidenceRes(status.confidence))
                )
            )
            val earlier = status.earlierNpvi
            val recent = status.recentNpvi
            if (earlier != null && recent != null) {
                append(' ')
                append(stringResource(R.string.lens_rhythm_trend, earlier.roundToInt(), recent.roundToInt()))
            }
        }
        is TendencyStatus.ReadAloudChecked -> buildString {
            append(
                stringResource(
                    R.string.lens_read_value,
                    (status.heardShare * 100).roundToInt(),
                    status.targetWords,
                    status.attempts
                )
            )
            if (status.oftenNotHeard.isNotEmpty()) {
                append(' ').append(stringResource(R.string.lens_read_often, status.oftenNotHeard.joinToString(", ")))
            }
        }
        is TendencyStatus.AiHint -> {
            val levels = status.levels.entries.joinToString(", ") { (key, level) ->
                "${dimensionName(key)} ${String.format(Locale.US, "%.1f", level)}"
            }
            stringResource(R.string.lens_ai_levels, levels)
        }
        is TendencyStatus.NotEnoughData -> when (item.tendency.check) {
            TendencyCheck.RHYTHM -> pluralStringResource(R.plurals.lens_need_rhythm, status.need, status.need, status.have)
            TendencyCheck.READ_ALOUD -> pluralStringResource(R.plurals.lens_need_read, status.need, status.need, status.have)
            else -> stringResource(R.string.lens_need_ai, item.tendency.relatedDimensions.joinToString(", ") { dimensionName(it) })
        }
        TendencyStatus.ExplainedOnly -> stringResource(R.string.lens_explained_only)
    }

private fun confidenceRes(confidence: MetricConfidence): Int = when (confidence) {
    MetricConfidence.LOW -> R.string.baseline_confidence_low
    MetricConfidence.MEDIUM -> R.string.baseline_confidence_medium
    MetricConfidence.HIGH -> R.string.baseline_confidence_high
}

/** The rubric's own name for a dimension, so the screen never shows a raw key. */
private fun dimensionName(key: String): String =
    BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics.flatMap { it.dimensions }.firstOrNull { it.key == key }?.name
        ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
