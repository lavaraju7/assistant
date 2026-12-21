package com.assistant.feature.story

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.story.Story
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.ScreenTopBar
import com.assistant.ui.components.SourceLabel
import com.assistant.ui.components.VCard
import com.assistant.ui.components.formatListDateTime
import kotlin.math.roundToInt
import com.assistant.ui.components.readableContentWidth

/** The story bank (P3.2, SPEC.md CC6): the user's own stories, to tell again and again. */
@Composable
fun StoryBankScreen(
    viewModel: StoryBankViewModel,
    onNavigateBack: () -> Unit,
    onOpenStory: (storyId: String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { ScreenTopBar(title = stringResource(R.string.story_bank_title), onBack = onNavigateBack) }
    ) { innerPadding ->
        if (state.isLoading) {
            Column(Modifier.fillMaxSize().padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).readableContentWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.story_bank_intro), style = MaterialTheme.typography.bodyMedium)
                    if (state.stories.isEmpty()) {
                        Text(
                            stringResource(R.string.story_bank_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PrimaryButton(stringResource(R.string.story_bank_add), viewModel::startNewStory, Modifier.fillMaxWidth(), icon = Icons.Default.Add)
                }
            }
            items(state.stories, key = { it.id }) { story ->
                StoryRow(story, state.tellingCounts[story.id] ?: 0, state.history[story.id]) { onOpenStory(story.id) }
            }
            if (state.archived.isNotEmpty()) {
                item {
                    TextButton(onClick = viewModel::toggleArchived) {
                        Text(
                            stringResource(
                                if (state.showArchived) R.string.story_bank_hide_archived else R.string.story_bank_show_archived,
                                state.archived.size
                            )
                        )
                    }
                }
                if (state.showArchived) {
                    items(state.archived, key = { it.id }) { story ->
                        StoryRow(story, state.tellingCounts[story.id] ?: 0, state.history[story.id]) { onOpenStory(story.id) }
                    }
                }
            }
        }
    }

    state.editor?.let { editor ->
        StoryEditorDialog(
            editor = editor,
            onChange = viewModel::updateEditor,
            onSave = { viewModel.saveEditor(onSaved = onOpenStory) },
            onCancel = viewModel::cancelEditor
        )
    }
}

@Composable
private fun StoryRow(story: Story, tellings: Int, history: StoryHistory?, onClick: () -> Unit) {
    VCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(story.title, style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(
                    R.string.story_row_meta,
                    stringResource(story.type.titleRes),
                    pluralStringResource(R.plurals.story_tellings, tellings, tellings)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (history != null) {
                Text(
                    stringResource(R.string.story_row_last, formatListDateTime(history.lastPractisedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                history.latestWpm?.let {
                    SourceLabel(measured = true)
                    Text(stringResource(R.string.wp_value_pace, it.roundToInt()), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
