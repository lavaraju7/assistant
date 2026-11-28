package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Storage entity for tracked skills (F10.1).
 */
@Entity(tableName = "skill")
data class SkillEntity(
    @PrimaryKey
    val id: String,
    val category: String,
    val name: String,
    val level: Double? = null,
    @ColumnInfo(name = "is_provisional")
    val isProvisional: Boolean,
    @ColumnInfo(name = "observation_count")
    val observationCount: Int,
    @ColumnInfo(name = "session_count")
    val sessionCount: Int,
    val spread: Double,
    val trend: String,
    @ColumnInfo(name = "last_assessed_at")
    val lastAssessedAt: Long
)
