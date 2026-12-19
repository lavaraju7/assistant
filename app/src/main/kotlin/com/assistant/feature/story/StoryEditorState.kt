package com.assistant.feature.story

import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryInput
import com.assistant.domain.story.StoryInputError
import com.assistant.domain.story.StoryType

/**
 * What the add or edit dialog holds while the user types (P3.2). [storyId] is null for a new story.
 * The rules are [StoryInput]'s; this only carries the text.
 */
data class StoryEditorState(
    val storyId: String? = null,
    val title: String = "",
    val type: StoryType = StoryType.MOMENT,
    val notes: String = "",
    /** Shown only after a save was tried, so an empty dialog does not open with an error. */
    val errors: Set<StoryInputError> = emptySet()
) {
    fun validated(): StoryEditorState = copy(errors = StoryInput.validate(title, notes))

    /** The story to store: [existing] keeps its id, creation time and archive state. */
    fun toStory(existing: Story?, newId: String, now: Long): Story = Story(
        id = existing?.id ?: newId,
        title = title.trim(),
        type = type,
        notes = notes.trim(),
        createdAt = existing?.createdAt ?: now,
        updatedAt = now,
        archived = existing?.archived ?: false
    )

    companion object {
        fun of(story: Story) = StoryEditorState(story.id, story.title, story.type, story.notes)
    }
}
