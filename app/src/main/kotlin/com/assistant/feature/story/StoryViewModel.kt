package com.assistant.feature.story

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.R
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.story.LoadStoryTellingsUseCase
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryComparison
import com.assistant.domain.story.StoryExercises
import com.assistant.domain.story.StoryRepository
import com.assistant.domain.story.StoryTelling
import com.assistant.domain.story.StoryTellings
import com.assistant.ui.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StoryUiState(
    val isLoading: Boolean = true,
    /** Null once loaded means the story does not exist (deleted elsewhere). */
    val story: Story? = null,
    /** What can be practised with this story: its type's telling first, then the story drills. */
    val exercises: List<PracticeExercise> = emptyList(),
    /** Oldest first. */
    val tellings: List<StoryTelling> = emptyList(),
    val comparison: StoryComparison? = null,
    val editor: StoryEditorState? = null,
    val confirmDelete: Boolean = false,
    val errorMessage: UiText? = null
) {
    /** Tellings still needed before a change is shown (PLAN.md ST5). */
    val tellingsUntilChange: Int get() = (StoryTellings.MIN_TELLINGS_FOR_CHANGE - tellings.size).coerceAtLeast(0)
}

/**
 * One story (P3.2, SPEC.md CC6–CC7): its tellings with measured facts and, apart from them, AI
 * story bands; first and latest side by side. It only reads stored results: a telling is recorded
 * in Practice and reviewed on the ordinary evaluation screen.
 */
@HiltViewModel
class StoryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val storyRepository: StoryRepository,
    private val learningRepository: LearningRepository,
    private val loadTellings: LoadStoryTellingsUseCase
) : ViewModel() {

    private val storyId: String = checkNotNull(savedStateHandle["storyId"])

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis

    private val _uiState = MutableStateFlow(StoryUiState())
    val uiState: StateFlow<StoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(storyRepository.observeStory(storyId), learningRepository.getExerciseAttemptsFlow()) { story, attempts ->
                story to attempts
            }.collect { (story, attempts) -> show(story, attempts) }
        }
    }

    private suspend fun show(story: Story?, attempts: List<com.assistant.domain.learning.ExerciseAttempt>) {
        try {
            val tellings = if (story == null) emptyList() else loadTellings.load(story.id, attempts)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    story = story,
                    exercises = story?.let(StoryExercises::forStory).orEmpty(),
                    tellings = tellings,
                    comparison = StoryTellings.compare(tellings),
                    errorMessage = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { it.copy(isLoading = false, errorMessage = UiText.of(R.string.story_error_loading)) }
        }
    }

    /** Called when the screen comes back into view: an evaluation may have been stored meanwhile. */
    fun refresh() {
        viewModelScope.launch {
            val story = storyRepository.getStory(storyId)
            show(story, learningRepository.getExerciseAttemptsFlow().first())
        }
    }

    fun startEdit() = _uiState.update { state -> state.copy(editor = state.story?.let(StoryEditorState::of)) }

    fun updateEditor(change: (StoryEditorState) -> StoryEditorState) =
        _uiState.update { state -> state.copy(editor = state.editor?.let(change)?.copy(errors = emptySet())) }

    fun cancelEditor() = _uiState.update { it.copy(editor = null) }

    fun saveEditor() {
        val existing = _uiState.value.story ?: return
        val editor = _uiState.value.editor?.validated() ?: return
        if (editor.errors.isNotEmpty()) {
            _uiState.update { it.copy(editor = editor) }
            return
        }
        viewModelScope.launch {
            storyRepository.saveStory(editor.toStory(existing, newId = existing.id, now = clock()))
            _uiState.update { it.copy(editor = null) }
        }
    }

    fun setArchived(archived: Boolean) {
        val story = _uiState.value.story ?: return
        viewModelScope.launch { storyRepository.saveStory(story.copy(archived = archived, updatedAt = clock())) }
    }

    fun askDelete() = _uiState.update { it.copy(confirmDelete = true) }

    fun cancelDelete() = _uiState.update { it.copy(confirmDelete = false) }

    /** Deletes the story; its recordings stay. [onDeleted] runs after the delete is stored. */
    fun confirmDelete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            storyRepository.deleteStory(storyId)
            _uiState.update { it.copy(confirmDelete = false) }
            onDeleted()
        }
    }
}
