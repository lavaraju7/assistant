package com.assistant.feature.story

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.evaluation.StoryRubric
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.story.ChangeDirection
import com.assistant.domain.story.ChangeKind
import com.assistant.domain.story.StoryComparison
import com.assistant.domain.story.StoryTelling
import com.assistant.domain.story.TellingChange
import com.assistant.domain.story.TellingFacts
import com.assistant.ui.asString
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.formatBand
import com.assistant.ui.components.formatClock
import com.assistant.ui.components.formatListDateTime
import com.assistant.ui.components.readableContentWidth
import kotlin.math.roundToInt

/**
 * One story (P3.2, SPEC.md CC6–CC7): what to practise with it, its tellings, and first and latest
 * telling side by side. Measured facts and AI opinion are shown in separate, labelled places.
 */
@Composable
fun StoryScreen(
    viewModel: StoryViewModel,
    onNavigateBack: () -> Unit,
    onPractise: (exerciseId: String, storyId: String) -> Unit,
    onOpenAnalytics: (recordingId: String) -> Unit,
    onOpenEvaluation: (recordingId: String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var menuOpen by remember { mutableStateOf(false) }
    val story = state.story

    Scaffold(
        topBar = {
            GradientTopBar(
                title = story?.title ?: stringResource(R.string.story_title_fallback),
                onBack = onNavigateBack,
                actions = {
                    if (story != null) {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.story_menu), tint = Color.White)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.story_action_edit)) }, onClick = { menuOpen = false; viewModel.startEdit() })
                            DropdownMenuItem(
                                text = { Text(stringResource(if (story.archived) R.string.story_action_unarchive else R.string.story_action_archive)) },
                                onClick = { menuOpen = false; viewModel.setArchived(!story.archived) }
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.story_action_delete)) }, onClick = { menuOpen = false; viewModel.askDelete() })
                        }
                    }
                }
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
            if (story == null) {
                Text(stringResource(R.string.story_not_found), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            Text(
                stringResource(story.type.titleRes) + if (story.archived) " · " + stringResource(R.string.story_archived) else "",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            if (story.notes.isNotBlank()) {
                NotesCard(story.notes)
            }

            PractiseCard(state.exercises) { exercise -> onPractise(exercise.id, story.id) }

            Text(stringResource(R.string.story_tellings_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (state.tellings.isEmpty()) {
                Text(
                    stringResource(R.string.story_tellings_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            state.comparison?.let { ComparisonCard(it, state.tellingsUntilChange) }
            state.tellings.asReversed().forEachIndexed { index, telling ->
                TellingCard(
                    number = state.tellings.size - index,
                    telling = telling,
                    onOpenAnalytics = { telling.recordingId?.let(onOpenAnalytics) },
                    onOpenEvaluation = { telling.recordingId?.let(onOpenEvaluation) }
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    state.editor?.let { editor ->
        StoryEditorDialog(editor = editor, onChange = viewModel::updateEditor, onSave = viewModel::saveEditor, onCancel = viewModel::cancelEditor)
    }
    if (state.confirmDelete) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text(stringResource(R.string.story_delete_title)) },
            text = { Text(stringResource(R.string.story_delete_body)) },
            confirmButton = { TextButton(onClick = { viewModel.confirmDelete(onDeleted = onNavigateBack) }) { Text(stringResource(R.string.story_action_delete)) } },
            dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text(stringResource(R.string.story_editor_cancel)) } }
        )
    }
}

@Composable
private fun NotesCard(notes: String) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.story_notes_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(notes, style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.story_editor_notes_private),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PractiseCard(exercises: List<PracticeExercise>, onPractise: (PracticeExercise) -> Unit) {
    val telling = exercises.firstOrNull() ?: return
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onPractise(telling) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.story_tell_it))
            }
            Text(telling.prompt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.story_drills_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            exercises.drop(1).forEach { drill ->
                OutlinedButton(onClick = { onPractise(drill) }, modifier = Modifier.fillMaxWidth()) {
                    Text(drill.title)
                }
            }
        }
    }
}

@Composable
private fun ComparisonCard(comparison: StoryComparison, tellingsUntilChange: Int) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.story_compare_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.story_compare_label_measured),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            FactsColumns(comparison.first.facts, comparison.latest.facts)
            Text(
                stringResource(R.string.story_compare_label_ai),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.tertiary
            )
            Row(Modifier.fillMaxWidth()) {
                AiSummary(comparison.first, Modifier.weight(1f), R.string.story_compare_first)
                AiSummary(comparison.latest, Modifier.weight(1f), R.string.story_compare_latest)
            }
            HorizontalDivider()
            if (comparison.canShowChange) {
                if (comparison.changes.isEmpty()) {
                    Text(stringResource(R.string.story_change_none), style = MaterialTheme.typography.bodySmall)
                }
                comparison.changes.forEach { ChangeLine(it) }
            } else {
                Text(
                    pluralStringResource(R.plurals.story_change_wait, tellingsUntilChange, tellingsUntilChange),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FactsColumns(first: TellingFacts?, latest: TellingFacts?) {
    Row(Modifier.fillMaxWidth()) {
        FactsSummary(first, Modifier.weight(1f), R.string.story_compare_first)
        FactsSummary(latest, Modifier.weight(1f), R.string.story_compare_latest)
    }
}

@Composable
private fun FactsSummary(facts: TellingFacts?, modifier: Modifier, headingRes: Int) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(headingRes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        if (facts == null) {
            Text(stringResource(R.string.story_facts_missing), style = MaterialTheme.typography.bodySmall)
        } else {
            factLines(facts).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun factLines(facts: TellingFacts): List<String> = listOf(
    stringResource(R.string.story_fact_length, formatClock((facts.durationSec * 1000).toLong())),
    stringResource(R.string.story_fact_pace, facts.wordsPerMinute.roundToInt()),
    stringResource(R.string.story_fact_fillers, String.format(java.util.Locale.getDefault(), "%.1f", facts.fillersPer100Words)),
    stringResource(R.string.story_fact_pauses, String.format(java.util.Locale.getDefault(), "%.1f", facts.pausesPerMinute))
)

@Composable
private fun AiSummary(telling: StoryTelling, modifier: Modifier, headingRes: Int) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(headingRes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        val ai = telling.ai
        Text(
            if (ai == null) stringResource(R.string.story_ai_none) else stringResource(R.string.story_ai_rating, formatBand(ai.mean)),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun ChangeLine(change: TellingChange) {
    val name = stringResource(
        when (change.kind) {
            ChangeKind.DURATION -> R.string.story_change_kind_length
            ChangeKind.PACE -> R.string.story_change_kind_pace
            ChangeKind.FILLERS -> R.string.story_change_kind_fillers
            ChangeKind.PAUSES -> R.string.story_change_kind_pauses
            ChangeKind.AI_STORY_MEAN -> R.string.story_change_kind_ai
        }
    )
    val direction = stringResource(
        when (change.direction) {
            ChangeDirection.LOWER -> R.string.story_change_lower
            ChangeDirection.SAME -> R.string.story_change_same
            ChangeDirection.HIGHER -> R.string.story_change_higher
        }
    )
    Text(stringResource(R.string.story_change_line, name, direction), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun TellingCard(number: Int, telling: StoryTelling, onOpenAnalytics: () -> Unit, onOpenEvaluation: () -> Unit) {
    val exerciseTitle = (PracticeExercise.BUILT_IN_EXERCISES + com.assistant.domain.story.StoryExercises.TELLINGS)
        .firstOrNull { it.id == telling.exerciseId }?.title ?: telling.exerciseId
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.story_telling_heading, number, exerciseTitle),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(formatListDateTime(telling.completedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.story_compare_label_measured), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            val facts = telling.facts
            Text(
                if (facts == null) stringResource(R.string.story_facts_missing) else factLines(facts).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall
            )
            Text(stringResource(R.string.story_compare_label_ai), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            val ai = telling.ai
            if (ai == null) {
                Text(stringResource(R.string.story_ai_none), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(stringResource(R.string.story_ai_rating, formatBand(ai.mean)), style = MaterialTheme.typography.bodySmall)
                Text(
                    StoryRubric.RUBRIC.dimensions.mapNotNull { dim -> ai.bands[dim.key]?.let { "${dim.name} $it" } }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (telling.recordingId != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAnalytics) { Text(stringResource(R.string.story_open_analytics)) }
                    OutlinedButton(onClick = onOpenEvaluation) {
                        Text(stringResource(if (ai == null) R.string.story_get_ai_review else R.string.story_open_ai_review))
                    }
                }
            }
        }
    }
}
