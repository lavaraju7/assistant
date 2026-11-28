package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage entity for exercise attempt history (F10.1).
 */
@Entity(
    tableName = "exercise_attempt",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("exercise_id"),
        Index("session_id"),
        Index("completed_at")
    ]
)
data class ExerciseAttemptEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String? = null,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long,
    val score: Double? = null,
    val notes: String? = null
)
