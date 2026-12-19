package com.assistant.feature.story

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class StoryBankUiState(
    val isLoading: Boolean = true,
    /** Stories in use, most recently changed first. */
    val stories: List<Story> = emptyList(),
    val archived: List<Story> = emptyList(),
    /** How many tellings each story has, by story id. */
    val tellingCounts: Map<String, Int> = emptyMap(),
    val showArchived: Boolean = false,
    /** The add dialog, null when closed. */
    val editor: StoryEditorState? = null
)

/** The story bank list (P3.2, SPEC.md CC6): the user's own stories, kept on the device. */
@HiltViewModel
class StoryBankViewModel @Inject constructor(
    private val storyRepository: StoryRepository,
    private val learningRepository: LearningRepository
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var newId: () -> String = { UUID.randomUUID().toString() }

    private val _uiState = MutableStateFlow(StoryBankUiState())
    val uiState: StateFlow<StoryBankUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(storyRepository.observeStories(), learningRepository.getExerciseAttemptsFlow()) { stories, attempts ->
                stories to attempts.mapNotNull { it.storyId }.groupingBy { it }.eachCount()
            }.collect { (stories, counts) ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        stories = stories.filterNot { it.archived },
                        archived = stories.filter { it.archived },
                        tellingCounts = counts
                    )
                }
            }
        }
    }

    fun toggleArchived() = _uiState.update { it.copy(showArchived = !it.showArchived) }

    fun startNewStory() = _uiState.update { it.copy(editor = StoryEditorState()) }

    fun updateEditor(change: (StoryEditorState) -> StoryEditorState) =
        _uiState.update { state -> state.copy(editor = state.editor?.let(change)?.copy(errors = emptySet())) }

    fun cancelEditor() = _uiState.update { it.copy(editor = null) }

    /** Saves the new story and passes its id to [onSaved]; with errors the dialog stays open and shows them. */
    fun saveEditor(onSaved: (storyId: String) -> Unit = {}) {
        val editor = _uiState.value.editor?.validated() ?: return
        if (editor.errors.isNotEmpty()) {
            _uiState.update { it.copy(editor = editor) }
            return
        }
        val story = editor.toStory(existing = null, newId = newId(), now = clock())
        viewModelScope.launch {
            storyRepository.saveStory(story)
            _uiState.update { it.copy(editor = null) }
            onSaved(story.id)
        }
    }
}
