package com.assistant.feature.analytics

import com.assistant.ui.asString
import com.assistant.ui.components.formatClock
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.theme.statusColors
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.metrics.DisfluencyItem
import com.assistant.domain.speech.metrics.DisfluencyType
import com.assistant.domain.speech.metrics.IntonationSlope
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.ObservationKind
import com.assistant.domain.speech.metrics.PauseClassification
import com.assistant.domain.speech.metrics.PauseEvent
import com.assistant.domain.speech.metrics.SpeechReport
import java.util.Locale
import com.assistant.ui.components.readableContentWidth

@Composable
fun SpeechAnalyticsScreen(
    viewModel: SpeechAnalyticsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToEvaluation: (String) -> Unit = {},
    onOpenReplay: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SpeechAnalyticsContent(
        uiState = uiState,
        onMetricConfidenceTapped = viewModel::showConfidenceDetails,
        onDismissConfidence = viewModel::dismissConfidenceDetails,
        onNavigateBack = onNavigateBack,
        onNavigateToEvaluation = onNavigateToEvaluation,
        onOpenReplay = onOpenReplay,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechAnalyticsContent(
    uiState: SpeechAnalyticsUiState,
    onMetricConfidenceTapped: (Measured<*>) -> Unit,
    onDismissConfidence: () -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToEvaluation: (String) -> Unit = {},
    onOpenReplay: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.analytics_title),
                onBack = onNavigateBack,
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .readableContentWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.analytics_analyzing_status))
                }
            }
        } else if (uiState.errorMessage != null || uiState.report == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .readableContentWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = uiState.errorMessage?.asString() ?: stringResource(R.string.analytics_report_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val report = uiState.report
            val recording = uiState.recording

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .readableContentWidth()
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Session summary chip row
                if (recording != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.analytics_duration, formatClock(recording.durationMs))) }
                        )
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.analytics_words, report.pace.value.wordCountExcludingFillers)) }
                        )
                    }
                }

                // Delivery replay (P2.1, decision 41): the recording with transcript in sync.
                recording?.let { rec ->
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onOpenReplay(rec.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.replay_open))
                    }
                }

                // 1. Speaking Pace Card (F6.1)
                PaceCard(
                    pace = report.pace,
                    onTapConfidence = { onMetricConfidenceTapped(report.pace) }
                )

                // 2. Pause Analysis Card (F6.2, F6.3)
                PauseCard(
                    pauses = report.pauses,
                    onTapConfidence = { onMetricConfidenceTapped(report.pauses) }
                )

                // Where word times came from (P2.2, AS1).
                WordTimingNote(report)

                // 3. Fluency & Transcript Card (F6.4, F6.5)
                FluencyCard(
                    fluency = report.fluency,
                    words = uiState.words,
                    onTapConfidence = { onMetricConfidenceTapped(report.fluency) }
                )
                SoundFillersNote(report)

                // P2.2 (report version 2): breath groups (AS4). Absent in older reports (AS7).
                report.breathGroups?.let { bg ->
                    BreathGroupsCard(bg, onTapConfidence = { onMetricConfidenceTapped(bg) })
                }

                // 4. Acoustic Measurements Card (F6.6)
                AcousticsCard(
                    acoustics = report.acoustics,
                    onTapConfidence = { onMetricConfidenceTapped(report.acoustics) }
                )

                // P2.2: per-sentence pitch range and flat-pitch stretches (AS5).
                report.pitchDetail?.let { pd ->
                    PitchDetailCard(pd, onTapConfidence = { onMetricConfidenceTapped(pd) })
                }

                // 5. Observations & Feedback Card (F6.7, F6.9)
                ObservationsCard(
                    report = report
                )

                // 6. AI Communication Evaluation Action (M5 Tasks 3 & 4)
                val recId = uiState.recording?.id
                if (recId != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lightbulb,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.evaluation_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = stringResource(R.string.analytics_get_structured_rubric_based_feedback),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            androidx.compose.material3.Button(
                                onClick = { onNavigateToEvaluation(recId) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.evaluation_btn_start))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        if (uiState.selectedMetricConfidence != null) {
            ConfidenceDetailsDialog(
                measured = uiState.selectedMetricConfidence,
                onDismiss = onDismissConfidence
            )
        }
    }
}

@Composable
fun PaceCard(
    pace: Measured<com.assistant.domain.speech.metrics.PaceMetrics>,
    onTapConfidence: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = pace.value
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.analytics_card_pace_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                ConfidenceBadge(confidence = pace.confidence, onClick = onTapConfidence)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.analytics_pace_overall),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.analytics_pace_wpm, metrics.overallWpm),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Column {
                    Text(
                        text = stringResource(R.string.analytics_pace_articulation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.analytics_pace_wpm, metrics.articulationWpm),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val consistencyLabel = if (metrics.paceConsistencyCv <= 0.15) {
                stringResource(R.string.analytics_pace_consistent, String.format(Locale.US, "%.2f", metrics.paceConsistencyCv))
            } else if (metrics.paceConsistencyCv <= 0.25) {
                stringResource(R.string.analytics_pace_moderate, String.format(Locale.US, "%.2f", metrics.paceConsistencyCv))
            } else {
                stringResource(R.string.analytics_pace_variable, String.format(Locale.US, "%.2f", metrics.paceConsistencyCv))
            }

            Text(
                text = consistencyLabel,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )

            if (metrics.windowedRates.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.analytics_10s_windowed_rates_min_wpm, metrics.minWindowWpm.toInt(), metrics.maxWindowWpm.toInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PauseCard(
    pauses: Measured<com.assistant.domain.speech.metrics.PauseMetrics>,
    onTapConfidence: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = pauses.value
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PauseCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.analytics_card_pauses_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                ConfidenceBadge(confidence = pauses.confidence, onClick = onTapConfidence)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.analytics_pause_count, metrics.count),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.analytics_pause_mean, metrics.meanDurationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.analytics_pause_rate, metrics.pausesPerMinute),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.analytics_pause_ratio, metrics.pauseRatio * 100.0),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (metrics.extendedSilenceCount > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.analytics_extended_silences_2_0s, metrics.extendedSilenceCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (metrics.pauses.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.analytics_pause_timeline),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    metrics.pauses.take(5).forEach { gap ->
                        PauseGapRow(gap)
                    }
                    if (metrics.pauses.size > 5) {
                        Text(
                            text = stringResource(R.string.analytics_more_pauses, metrics.pauses.size - 5),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PauseGapRow(gap: PauseEvent) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.analytics_ms, formatClock(gap.startMs), gap.durationMs),
            style = MaterialTheme.typography.labelSmall
        )
        Text(
            text = gap.classification.name.lowercase().replace('_', ' '),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = when (gap.classification) {
                PauseClassification.NATURAL -> MaterialTheme.colorScheme.primary
                PauseClassification.EMPHASIS_OR_TRANSITION -> MaterialTheme.colorScheme.secondary
                PauseClassification.THINKING -> MaterialTheme.colorScheme.tertiary
                PauseClassification.HESITATION -> statusColors().caution
                PauseClassification.POSSIBLY_UNNECESSARY -> MaterialTheme.colorScheme.error
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FluencyCard(
    fluency: Measured<com.assistant.domain.speech.metrics.FluencyMetrics>,
    words: List<AsrWord>,
    onTapConfidence: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = fluency.value
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.analytics_card_fluency_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                ConfidenceBadge(confidence = fluency.confidence, onClick = onTapConfidence)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.analytics_fillers_count, metrics.fillersCount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.analytics_fillers_per_100_words, metrics.fillersPer100Words),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.analytics_repetitions_count, metrics.repetitionsCount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.analytics_restarts_count, metrics.restartsCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (metrics.possibleFillersCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.analytics_possible_fillers_count, metrics.possibleFillersCount) + " (context-dependent)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            if (words.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.analytics_transcript_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp)
                ) {
                    val status = statusColors()
                    val disfluentItems = metrics.items
                    val annotatedString = buildAnnotatedString {
                        words.forEach { asrWord ->
                            val clean = asrWord.word.lowercase().trim('.', ',', '?', '!', '"', '\'')
                            val isDisfluent = disfluentItems.any { item ->
                                (asrWord.startMs > 0 && asrWord.startMs >= item.startMs && asrWord.endMs <= item.endMs) ||
                                clean == item.text.lowercase().trim('.', ',', '?', '!', '"', '\'') ||
                                item.text.lowercase().split(" ").contains(clean)
                            }
                            if (isDisfluent) {
                                withStyle(
                                    SpanStyle(
                                        color = status.caution,
                                        fontWeight = FontWeight.Bold,
                                        background = status.cautionContainer
                                    )
                                ) {
                                    append(asrWord.word)
                                }
                            } else {
                                append(asrWord.word)
                            }
                            append(" ")
                        }
                    }

                    Text(
                        text = annotatedString,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
fun AcousticsCard(
    acoustics: Measured<com.assistant.domain.speech.metrics.AcousticMetrics>,
    onTapConfidence: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = acoustics.value
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.analytics_card_acoustics_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                ConfidenceBadge(confidence = acoustics.confidence, onClick = onTapConfidence)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    val pitchMedian = metrics.pitch?.medianF0Hz ?: 0.0
                    val pitchSpread = metrics.pitch?.stdDevSemitones ?: 0.0
                    Text(
                        text = stringResource(R.string.analytics_pitch_median, pitchMedian),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.analytics_pitch_spread, pitchSpread),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.analytics_loudness_mean, metrics.loudness.meanDbfs),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.analytics_rhythm_cv, metrics.rhythmDurationCv),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (metrics.sentenceIntonations.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.analytics_sentence_intonation), style = MaterialTheme.typography.labelSmall)
                    metrics.sentenceIntonations.take(4).forEach { intonation ->
                        when (intonation.label) {
                            IntonationSlope.RISING -> Icon(
                                Icons.Default.TrendingUp,
                                contentDescription = stringResource(R.string.analytics_rising),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            IntonationSlope.FALLING -> Icon(
                                Icons.Default.TrendingDown,
                                contentDescription = stringResource(R.string.analytics_falling),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            IntonationSlope.FLAT -> Icon(
                                Icons.AutoMirrored.Filled.TrendingFlat,
                                contentDescription = stringResource(R.string.analytics_flat),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Text(
                    text = stringResource(R.string.analytics_loudness_disclosure),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}

@Composable
fun ObservationsCard(
    report: SpeechReport,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.analytics_card_observations_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (report.positives.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.analytics_positives_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                report.positives.forEach { pos ->
                    Row(
                        modifier = Modifier.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .padding(top = 2.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = pos, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (report.improvementAreas.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.analytics_improvements_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                report.improvementAreas.forEach { imp ->
                    Row(
                        modifier = Modifier.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .size(16.dp)
                                .padding(top = 2.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = imp, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (report.observations.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.analytics_timeline_observations),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                report.observations.forEach { obs ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${formatClock(obs.startMs)} - ${obs.text}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ConfidenceBadge(
    confidence: MetricConfidence,
    onClick: () -> Unit
) {
    val status = statusColors()
    val (label, color) = when (confidence) {
        MetricConfidence.HIGH -> stringResource(R.string.analytics_high_conf) to status.good
        MetricConfidence.MEDIUM -> stringResource(R.string.analytics_med_conf) to status.caution
        MetricConfidence.LOW -> stringResource(R.string.analytics_low_conf) to status.bad
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, color, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun ConfidenceDetailsDialog(
    measured: Measured<*>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.analytics_confidence_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.analytics_confidence_level),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = measured.confidence.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusColors().let { status ->
                            when (measured.confidence) {
                                MetricConfidence.HIGH -> status.good
                                MetricConfidence.MEDIUM -> status.caution
                                MetricConfidence.LOW -> status.bad
                            }
                        }
                    )
                }

                if (measured.limitations.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.analytics_honest_limitations),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    measured.limitations.forEach { limitation ->
                        Text(
                            text = "• $limitation",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.analytics_no_reliability_limitations_flagged_for),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.analytics_got_it))
            }
        }
    )
}

