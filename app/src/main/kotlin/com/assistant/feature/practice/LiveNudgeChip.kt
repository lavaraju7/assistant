package com.assistant.feature.practice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.speech.live.LiveNudge
import com.assistant.domain.speech.live.LiveNudgeType

/**
 * The live coach's nudge (P2.3, decision 51): a small chip for a few seconds, labelled as a
 * measurement. It never makes a sound, since the microphone is recording. Space is reserved
 * while recording so the controls below do not move when a nudge appears.
 */
@Composable
fun LiveNudgeArea(
    isRecording: Boolean,
    nudge: LiveNudge?,
    vibrate: Boolean,
    needsVadModel: Boolean,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(nudge) {
        if (nudge != null && vibrate) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    if (!isRecording) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        if (needsVadModel) {
            Text(
                text = stringResource(R.string.live_coach_needs_vad),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        AnimatedVisibility(visible = nudge != null, enter = fadeIn(), exit = fadeOut()) {
            val type = nudge?.type ?: return@AnimatedVisibility
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                Icon(
                    imageVector = type.icon(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(type.message()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = stringResource(R.string.live_coach_measured_label),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private fun LiveNudgeType.icon(): ImageVector = when (this) {
    LiveNudgeType.LONG_SILENCE -> Icons.Default.HourglassEmpty
    LiveNudgeType.LONG_RUN -> Icons.Default.Timer
    LiveNudgeType.POSSIBLE_FILLER -> Icons.Default.GraphicEq
    LiveNudgeType.FASTER_THAN_USUAL -> Icons.Default.Speed
}

fun LiveNudgeType.message(): Int = when (this) {
    LiveNudgeType.LONG_SILENCE -> R.string.live_nudge_long_silence
    LiveNudgeType.LONG_RUN -> R.string.live_nudge_long_run
    LiveNudgeType.POSSIBLE_FILLER -> R.string.live_nudge_possible_filler
    LiveNudgeType.FASTER_THAN_USUAL -> R.string.live_nudge_faster
}
