package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryType

/**
 * A story in the story bank (P3.2, SPEC.md CC6). [type] holds a [StoryType] name. Tellings link
 * to a story through `exercise_attempt.story_id`.
 */
@Entity(tableName = "story", indices = [Index("updated_at")])
data class StoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,
    val notes: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val archived: Boolean
) {
    /** Null when the stored type is unknown. */
    fun toDomain(): Story? {
        val storyType = StoryType.entries.firstOrNull { it.name == type } ?: return null
        return Story(id, title, storyType, notes, createdAt, updatedAt, archived)
    }

    companion object {
        fun fromDomain(story: Story) = StoryEntity(
            id = story.id,
            title = story.title,
            type = story.type.name,
            notes = story.notes,
            createdAt = story.createdAt,
            updatedAt = story.updatedAt,
            archived = story.archived
        )
    }
}
