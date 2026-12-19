package com.assistant.feature.story

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.assistant.domain.speech.DictationFit
import com.assistant.ui.components.DictationMic
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryInputError
import com.assistant.domain.story.StoryType

@get:StringRes
val StoryType.titleRes: Int
    get() = when (this) {
        StoryType.MOMENT -> R.string.story_type_moment
        StoryType.PROBLEM_SOLVED -> R.string.story_type_problem
        StoryType.LESSON -> R.string.story_type_lesson
        StoryType.EXAMPLE -> R.string.story_type_example
        StoryType.PITCH -> R.string.story_type_pitch
    }

/** The add and edit dialog. The notes field says plainly that notes never reach the AI (ST3). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoryEditorDialog(
    editor: StoryEditorState,
    onChange: ((StoryEditorState) -> StoryEditorState) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(stringResource(if (editor.storyId == null) R.string.story_editor_new else R.string.story_editor_edit))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = editor.title,
                    onValueChange = { value -> onChange { it.copy(title = value) } },
                    label = { Text(stringResource(R.string.story_editor_title)) },
                    trailingIcon = {
                        DictationMic("story_title", editor.title, { value -> onChange { it.copy(title = value) } }, fit = DictationFit.LINE)
                    },
                    singleLine = true,
                    isError = editor.errors.any { it == StoryInputError.TITLE_MISSING || it == StoryInputError.TITLE_TOO_LONG },
                    supportingText = {
                        when {
                            StoryInputError.TITLE_MISSING in editor.errors -> Text(stringResource(R.string.story_error_title_missing))
                            StoryInputError.TITLE_TOO_LONG in editor.errors ->
                                Text(stringResource(R.string.story_error_title_too_long, Story.MAX_TITLE_LENGTH))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.story_editor_type), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StoryType.entries.forEach { type ->
                        FilterChip(
                            selected = editor.type == type,
                            onClick = { onChange { it.copy(type = type) } },
                            label = { Text(stringResource(type.titleRes)) }
                        )
                    }
                }
                OutlinedTextField(
                    value = editor.notes,
                    onValueChange = { value -> onChange { it.copy(notes = value) } },
                    label = { Text(stringResource(R.string.story_editor_notes)) },
                    trailingIcon = {
                        DictationMic("story_notes", editor.notes, { value -> onChange { it.copy(notes = value) } })
                    },
                    isError = StoryInputError.NOTES_TOO_LONG in editor.errors,
                    supportingText = {
                        Text(
                            if (StoryInputError.NOTES_TOO_LONG in editor.errors) {
                                stringResource(R.string.story_error_notes_too_long, Story.MAX_NOTES_LENGTH)
                            } else {
                                stringResource(R.string.story_editor_notes_private)
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text(stringResource(R.string.story_editor_save)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.story_editor_cancel)) } }
    )
}
