package com.assistant.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.profile.UsualSpeaking
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The user's own pace and filler targets (decision 119). The defaults are labelled as starting
 * points, and the user's usual values are shown beside the sliders as a measured reference.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeakingTargetsCard(
    targets: SpeakingTargets,
    usual: UsualSpeaking?,
    onChange: (paceMin: Double, paceMax: Double, fillersMax: Double) -> Unit,
    onChangeFinished: () -> Unit,
    onReset: () -> Unit
) {
    val paceLabel = stringResource(R.string.settings_targets_pace, targets.paceMinWpm.roundToInt(), targets.paceMaxWpm.roundToInt())
    val fillerLabel = stringResource(R.string.settings_targets_fillers, oneDecimal(targets.fillersMaxPer100Words))
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.settings_targets_label), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.settings_targets_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(paceLabel, style = MaterialTheme.typography.bodyMedium)
            RangeSlider(
                value = targets.paceMinWpm.toFloat()..targets.paceMaxWpm.toFloat(),
                onValueChange = { range -> onChange(range.start.toDouble(), range.endInclusive.toDouble(), targets.fillersMaxPer100Words) },
                onValueChangeFinished = onChangeFinished,
                valueRange = SpeakingTargets.PACE_LIMITS.start.toFloat()..SpeakingTargets.PACE_LIMITS.endInclusive.toFloat(),
                steps = PACE_STEPS,
                modifier = Modifier.semantics { contentDescription = paceLabel }
            )

            Text(fillerLabel, style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = targets.fillersMaxPer100Words.toFloat(),
                onValueChange = { onChange(targets.paceMinWpm, targets.paceMaxWpm, (it * 2).roundToInt() / 2.0) },
                onValueChangeFinished = onChangeFinished,
                valueRange = SpeakingTargets.FILLER_LIMITS.start.toFloat()..SpeakingTargets.FILLER_LIMITS.endInclusive.toFloat(),
                steps = FILLER_STEPS,
                modifier = Modifier.semantics { contentDescription = fillerLabel }
            )

            Text(
                if (usual == null) stringResource(R.string.settings_targets_usual_none)
                else stringResource(R.string.settings_targets_usual, usual.medianWpm.roundToInt(), oneDecimal(usual.medianFillersPer100Words), usual.recordings),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!targets.isDefault) {
                TextButton(onClick = onReset) { Text(stringResource(R.string.settings_targets_reset)) }
            }
        }
    }
}

private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

/** 80 to 220 in steps of 5. */
private const val PACE_STEPS = 27

/** 0.5 to 10 in steps of 0.5. */
private const val FILLER_STEPS = 18
