package com.assistant.feature.evaluation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.attempt.AttemptComparison
import com.assistant.domain.attempt.Measure
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.PackExercise
import com.assistant.domain.evaluation.Takeaway
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.ui.UiText
import com.assistant.ui.components.CardTint
import com.assistant.ui.components.Evidence
import com.assistant.ui.components.EvidenceLabel
import com.assistant.ui.components.MetricRow
import com.assistant.ui.components.Overline
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.SecondaryButton
import com.assistant.ui.components.TargetScale
import com.assistant.ui.components.TranscriptQuote
import com.assistant.ui.components.VCard
import com.assistant.ui.theme.VaagmiTokens
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** When and how long, and Replay when there is audio (DESIGN-SPEC.md 6.4, first row). */
@Composable
internal fun FeedbackHeader(recordedAtMs: Long?, durationMs: Long?, onReplay: (() -> Unit)?) {
    if (recordedAtMs == null && onReplay == null) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (recordedAtMs != null) {
                val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(recordedAtMs))
                Text(
                    text = durationMs?.let { stringResource(R.string.feedback_header_meta, date, lengthText(it)) } ?: date,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (onReplay != null) SecondaryButton(stringResource(R.string.feedback_replay), onReplay, icon = Icons.Outlined.PlayArrow)
    }
}

@Composable
private fun lengthText(durationMs: Long): String {
    val total = (durationMs / 1000).toInt()
    return if (total >= 60) stringResource(R.string.feedback_length_min_sec, total / 60, total % 60)
    else stringResource(R.string.feedback_length_sec, total)
}

/**
 * The charcoal takeaway panel: one sentence from the AI (labelled), and the screen's one primary
 * action. "Practise again" is primary when the recording was an exercise; the next exercise is
 * then a secondary choice. Without an exercise the next one is primary.
 */
@Composable
internal fun TakeawayPanel(
    takeaway: Takeaway,
    practiseAgainExerciseId: String?,
    nextExercise: PackExercise?,
    onPractise: (String) -> Unit
) {
    val sentence = takeaway.priority?.suggestion?.takeIf { it.isNotBlank() }
        ?: takeaway.priority?.point?.takeIf { it.isNotBlank() }
        ?: takeaway.strengths.firstOrNull()?.point
    if (sentence == null && practiseAgainExerciseId == null && nextExercise == null) return
    VCard(Modifier.fillMaxWidth(), tint = CardTint.CHARCOAL) {
        Overline(stringResource(R.string.feedback_takeaway_overline), color = VaagmiTokens.colors.onInverseLabel)
        if (sentence != null) {
            Text(sentence, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3), verticalAlignment = Alignment.CenterVertically) {
            when {
                practiseAgainExerciseId != null -> {
                    PrimaryButton(
                        stringResource(R.string.feedback_practise_again),
                        onClick = { onPractise(practiseAgainExerciseId) },
                        icon = Icons.Outlined.Refresh
                    )
                    Text(
                        stringResource(R.string.feedback_practise_again_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaagmiTokens.colors.onInverseLabel,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                nextExercise != null -> PrimaryButton(
                    stringResource(R.string.feedback_next_exercise, nextExercise.title),
                    onClick = { onPractise(nextExercise.id) },
                    icon = Icons.AutoMirrored.Outlined.ArrowForward
                )
            }
        }
        if (practiseAgainExerciseId != null && nextExercise != null && nextExercise.id != practiseAgainExerciseId) {
            SecondaryButton(
                stringResource(R.string.feedback_next_exercise, nextExercise.title),
                onClick = { onPractise(nextExercise.id) },
                icon = Icons.AutoMirrored.Outlined.ArrowForward
            )
        }
    }
}

/** Measured | AI opinion: side by side at 600 dp and wider, stacked Measured first below that. */
@Composable
internal fun FeedbackColumns(measured: (@Composable () -> Unit)?, ai: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp && measured != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
                Column(Modifier.weight(1f)) { measured() }
                Column(Modifier.weight(1f)) { ai() }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
                measured?.invoke()
                ai()
            }
        }
    }
}

/**
 * What was measured from the audio, each value against the user's target where there is one and
 * with how it moved since the last comparable attempt. A metric that could not be measured keeps
 * its row and says why.
 */
@Composable
internal fun MeasuredColumn(report: SpeechReport?, comparison: AttemptComparison?, targets: SpeakingTargets) {
    VCard(Modifier.fillMaxWidth(), tint = CardTint.TEAL) {
        if (report == null) {
            ColumnHeading(stringResource(R.string.feedback_measured)) { EvidenceLabel(Evidence.NotEnough(UiText.of(R.string.feedback_not_measured))) }
            Text(stringResource(R.string.feedback_not_measured_reason), style = MaterialTheme.typography.bodyMedium)
            return@VCard
        }
        ColumnHeading(stringResource(R.string.feedback_measured)) { EvidenceLabel(Evidence.Measured(report.pace.confidence)) }
        val pace = report.pace.value.overallWpm
        val paceTarget = targets.paceMinWpm..targets.paceMaxWpm
        MetricRow(
            name = stringResource(R.string.feedback_metric_pace),
            value = stringResource(R.string.feedback_value_wpm, pace.roundToInt()),
            position = pace,
            target = paceTarget,
            scale = TargetScale(SpeakingTargets.PACE_LIMITS.start, SpeakingTargets.PACE_LIMITS.endInclusive),
            targetText = targetText(pace, paceTarget, "${targets.paceMinWpm.roundToInt()}–${targets.paceMaxWpm.roundToInt()}"),
            change = FeedbackChanges.of(comparison, Measure.PACE, targets)
        )
        val fillers = report.fluency.value.fillersPer100Words
        val fillerTarget = 0.0..targets.fillersMaxPer100Words
        MetricRow(
            name = stringResource(R.string.feedback_metric_fillers),
            value = stringResource(R.string.feedback_value_per_100, fillers),
            position = fillers,
            target = fillerTarget,
            scale = TargetScale(0.0, SpeakingTargets.FILLER_LIMITS.endInclusive),
            targetText = targetText(fillers, fillerTarget, "≤ " + String.format(Locale.getDefault(), "%.1f", targets.fillersMaxPer100Words)),
            change = FeedbackChanges.of(comparison, Measure.FILLERS, targets)
        )
        MetricRow(
            name = stringResource(R.string.feedback_metric_pauses),
            value = stringResource(R.string.feedback_value_per_minute, report.pauses.value.pausesPerMinute),
            change = FeedbackChanges.of(comparison, Measure.PAUSES, targets)
        )
        val pitch = report.acoustics.value.pitch
        MetricRow(
            name = stringResource(R.string.feedback_metric_pitch),
            value = pitch?.takeIf { it.voicedRatio > 0.0 }?.let { stringResource(R.string.feedback_value_semitones, it.stdDevSemitones) },
            unavailableReason = UiText.of(if (pitch == null) R.string.feedback_pitch_not_in_report else R.string.feedback_pitch_unavailable)
        )
    }
}

@Composable
private fun targetText(value: Double, target: ClosedFloatingPointRange<Double>, range: String): String = stringResource(
    when {
        value < target.start -> R.string.feedback_target_below
        value > target.endInclusive -> R.string.feedback_target_above
        else -> R.string.feedback_target_inside
    },
    range
)

/**
 * The AI's view of this one answer, always labelled and with its caveat. Its per-skill lines are
 * about "this answer"; one answer never changes a skill rating (Hard Rule 6).
 */
@Composable
internal fun AiOpinionColumn(
    assessment: AssessmentRecord?,
    takeaway: Takeaway?,
    links: TranscriptLinks?,
    dimensionName: (String) -> String
) {
    VCard(Modifier.fillMaxWidth(), tint = CardTint.CORAL) {
        val report = assessment?.report
        val partial = report != null && (report.notAssessable.isNotEmpty() || assessment.confidence == AssessmentConfidence.LOW)
        // The label itself says "On this device · can be wrong" (DESIGN-SPEC.md 6.4, item 4).
        ColumnHeading(stringResource(R.string.feedback_ai)) { EvidenceLabel(Evidence.AiOpinion(partial = partial)) }
        if (assessment == null || report == null) {
            Text(stringResource(R.string.feedback_ai_pending), style = MaterialTheme.typography.bodyMedium)
            return@VCard
        }
        var anyQuote = false
        takeaway?.strengths?.firstOrNull()?.let { strength ->
            Overline(stringResource(R.string.feedback_ai_worked), color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(strength.point, style = MaterialTheme.typography.bodyLarge)
            if (Quote(strength.evidence, links)) anyQuote = true
        }
        takeaway?.priority?.let { problem ->
            Overline(stringResource(R.string.feedback_ai_try_next), color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(problem.point, style = MaterialTheme.typography.bodyLarge)
            if (Quote(problem.evidence, links)) anyQuote = true
        }
        if (anyQuote) {
            Text(stringResource(R.string.feedback_quote_hint), style = MaterialTheme.typography.bodySmall)
        }
        val scored = report.dimensions.filter { it.key !in report.notAssessable }
        if (scored.isNotEmpty()) {
            Overline(stringResource(R.string.feedback_this_answer), color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (report.notAssessable.isNotEmpty()) {
                Text(
                    stringResource(R.string.feedback_partial_review, scored.size, scored.size + report.notAssessable.size),
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (assessment.confidence == AssessmentConfidence.LOW) {
                Text(stringResource(R.string.feedback_short_review), style = MaterialTheme.typography.bodySmall)
            }
            scored.forEach { dim ->
                Row(Modifier.fillMaxWidth()) {
                    Text(dimensionName(dim.key), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.feedback_band_of_five, dim.band), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Text(stringResource(R.string.feedback_no_skill_change), style = MaterialTheme.typography.bodySmall)
    }
}

/** A column's heading with its evidence label beside it, wrapping below at large font sizes. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColumnHeading(title: String, label: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2),
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        label()
    }
}

/**
 * A quoted passage: a [TranscriptQuote] that opens the transcript when the words are found there,
 * plain italic text otherwise. Returns true when it was tappable.
 */
@Composable
internal fun Quote(text: String, links: TranscriptLinks?, measured: Boolean = false): Boolean {
    if (text.isBlank()) return false
    val linked = links != null && links.matches(text)
    if (linked) {
        TranscriptQuote(text, measured = measured, onOpen = { links!!.show(text) })
    } else {
        Text("“$text”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
    }
    return linked
}
