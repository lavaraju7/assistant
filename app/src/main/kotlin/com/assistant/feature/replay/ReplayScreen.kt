package com.assistant.feature.replay

import com.assistant.ui.components.formatClock
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.assistant.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.assistant.domain.speech.DeliveryTimeline
import com.assistant.ui.components.ScreenTopBar
import com.assistant.ui.components.VCard
import com.assistant.ui.theme.statusColors
import com.assistant.ui.components.readableContentWidth
import java.util.Locale

/** The marks on the waveform and transcript. All of them are measured, so none uses the AI's coral. */
private data class ReplayMarks(val pause: Color, val filler: Color, val soundFiller: Color, val liveNudge: Color)

@Composable
private fun replayMarks() = ReplayMarks(
    pause = MaterialTheme.colorScheme.secondary,
    filler = statusColors().caution,
    soundFiller = statusColors().good,
    liveNudge = MaterialTheme.colorScheme.onSurfaceVariant
)

/**
 * Delivery replay (P2.1, SPEC section 11): waveform with pause bands and filler marks, a playhead,
 * and the transcript with the current word highlighted. Tapping a word, pause, filler or the
 * waveform seeks there.
 */
@Composable
fun ReplayScreen(viewModel: ReplayViewModel, onNavigateBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { viewModel.stopPlayback() } }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = stringResource(R.string.replay_title), onBack = onNavigateBack)
        val timeline = state.timeline
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            timeline == null -> Notice(stringResource(R.string.replay_not_found), Modifier.padding(16.dp))
            else -> ReplayContent(state, timeline, viewModel::togglePlay, viewModel::seekTo)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayContent(
    state: ReplayUiState,
    timeline: DeliveryTimeline,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val activeWord = timeline.activeWordIndex(state.positionMs)
    val marks = replayMarks()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .readableContentWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (state.problem) {
            ReplayProblem.AUDIO_DELETED -> Notice(stringResource(R.string.replay_audio_deleted))
            ReplayProblem.AUDIO_UNREADABLE -> Notice(stringResource(R.string.replay_audio_unreadable))
            else -> {}
        }
        // DR4 with P2.2: the note follows how many words the speech-timing model placed.
        val share = timeline.alignedWordShare
        when {
            timeline.wordTimingEstimated && (share == null || share == 0.0) -> Notice(stringResource(R.string.replay_timing_approximate))
            share != null && share < 1.0 -> Notice(stringResource(R.string.replay_timing_partly_measured, (share * 100).toInt()))
            else -> {}
        }

        VCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Waveform(
                    envelope = state.envelope,
                    timeline = timeline,
                    positionMs = state.positionMs,
                    onSeekFraction = { f -> onSeek((f * timeline.durationMs).toLong()) },
                    enabled = state.canPlay
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = onTogglePlay, enabled = state.canPlay) {
                        Icon(
                            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(if (state.isPlaying) R.string.replay_pause else R.string.replay_play)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${formatClock(state.positionMs)} / ${formatClock(timeline.durationMs)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LegendItem(marks.pause.copy(alpha = 0.35f), stringResource(R.string.replay_legend_pause))
                    LegendItem(marks.filler, stringResource(R.string.replay_legend_filler))
                }
                if (timeline.soundFillers.isNotEmpty()) {
                    LegendItem(marks.soundFiller.copy(alpha = 0.5f), stringResource(R.string.replay_legend_sound_filler))
                }
                if (timeline.liveNudgeTimes.isNotEmpty()) {
                    LegendItem(marks.liveNudge, stringResource(R.string.replay_legend_live_nudge))
                }
            }
        }

        Text(stringResource(R.string.replay_transcript), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (timeline.words.isEmpty()) {
            Notice(stringResource(R.string.replay_no_transcript))
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var pauseIdx = 0
                timeline.words.forEach { word ->
                    // A pause marker before the first word that starts after it (DR3).
                    while (pauseIdx < timeline.pauses.size && timeline.pauses[pauseIdx].endMs <= word.startMs) {
                        val pause = timeline.pauses[pauseIdx]
                        PauseChip(pause.endMs - pause.startMs) { onSeek(pause.startMs) }
                        pauseIdx++
                    }
                    WordChip(
                        text = word.text,
                        active = word.index == activeWord,
                        filler = word.isFiller,
                        onClick = { onSeek(word.startMs) }
                    )
                }
            }
        }
    }
}

@Composable
private fun Waveform(
    envelope: FloatArray?,
    timeline: DeliveryTimeline,
    positionMs: Long,
    onSeekFraction: (Float) -> Unit,
    enabled: Boolean
) {
    val marks = replayMarks()
    val barColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val playhead = MaterialTheme.colorScheme.onSurface
    val waveformDescription = stringResource(R.string.replay_waveform_description)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp)
            .semantics { contentDescription = waveformDescription }
            .clip(RoundedCornerShape(8.dp))
            .background(trackColor.copy(alpha = 0.4f))
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { offset -> onSeekFraction((offset.x / size.width).coerceIn(0f, 1f)) }
            }
    ) {
        val w = size.width
        val h = size.height
        timeline.pauses.forEach { p ->
            val x0 = timeline.fraction(p.startMs) * w
            val x1 = timeline.fraction(p.endMs) * w
            drawRect(marks.pause.copy(alpha = 0.25f), topLeft = Offset(x0, 0f), size = Size(maxOf(x1 - x0, 2f), h))
        }
        envelope?.let { env ->
            val step = w / env.size
            env.forEachIndexed { i, v ->
                val barH = maxOf(v * h * 0.9f, 2f)
                drawRect(
                    barColor,
                    topLeft = Offset(i * step + step * 0.15f, (h - barH) / 2f),
                    size = Size(step * 0.7f, barH)
                )
            }
        }
        // Likely filled pauses heard in the sound (AS3): a band along the bottom edge.
        timeline.soundFillers.forEach { r ->
            val x0 = timeline.fraction(r.first) * w
            val x1 = timeline.fraction(r.last) * w
            drawRect(marks.soundFiller.copy(alpha = 0.5f), topLeft = Offset(x0, h * 0.82f), size = Size(maxOf(x1 - x0, 3f), h * 0.18f))
        }
        timeline.words.filter { it.isFiller }.forEach { f ->
            val x = timeline.fraction(f.startMs) * w
            drawRect(marks.filler, topLeft = Offset(x - 2f, 0f), size = Size(4f, h * 0.18f))
        }
        // Where a live coach hint was shown while recording (P2.3, LC7): a small triangle on top.
        timeline.liveNudgeTimes.forEach { t ->
            val x = timeline.fraction(t) * w
            val tri = androidx.compose.ui.graphics.Path().apply {
                moveTo(x - 7f, 0f); lineTo(x + 7f, 0f); lineTo(x, 12f); close()
            }
            drawPath(tri, marks.liveNudge)
        }
        val px = timeline.fraction(positionMs) * w
        drawRect(playhead, topLeft = Offset(px - 1.5f, 0f), size = Size(3f, h))
    }
}

@Composable
private fun WordChip(text: String, active: Boolean, filler: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
        color = when {
            filler -> statusColors().caution
            active -> MaterialTheme.colorScheme.onPrimary
            else -> MaterialTheme.colorScheme.onSurface
        },
        textDecoration = if (filler) TextDecoration.Underline else null,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 1.dp)
    )
}

@Composable
private fun PauseChip(durationMs: Long, onClick: () -> Unit) {
    Text(
        text = stringResource(R.string.replay_pause_marker, String.format(Locale.getDefault(), "%.1f", durationMs / 1000.0)),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Notice(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(12.dp)
    )
}

