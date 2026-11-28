package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage entity for personal memory items (F10.1, F10.5).
 */
@Entity(
    tableName = "memory_item",
    indices = [
        Index("type"),
        Index("status"),
        Index("updated_at")
    ]
)
data class MemoryItemEntity(
    @PrimaryKey
    val id: String,
    val type: String, // PREFERENCE, GOAL, RECURRING_MISTAKE, STRENGTH
    val status: String, // SUGGESTED, CONFIRMED, REJECTED
    val content: String,
    @ColumnInfo(name = "skill_id")
    val skillId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
