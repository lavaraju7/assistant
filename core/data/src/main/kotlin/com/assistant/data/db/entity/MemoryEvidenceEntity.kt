package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage entity linking memory items to evidence (F10.4).
 */
@Entity(
    tableName = "memory_evidence",
    foreignKeys = [
        ForeignKey(
            entity = MemoryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["memory_item_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TurnEntity::class,
            parentColumns = ["id"],
            childColumns = ["turn_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = RecordingEntity::class,
            parentColumns = ["id"],
            childColumns = ["recording_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AssessmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["assessment_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("memory_item_id"),
        Index("session_id"),
        Index("turn_id"),
        Index("recording_id"),
        Index("assessment_id")
    ]
)
data class MemoryEvidenceEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "memory_item_id")
    val memoryItemId: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "turn_id")
    val turnId: String? = null,
    @ColumnInfo(name = "recording_id")
    val recordingId: String? = null,
    @ColumnInfo(name = "assessment_id")
    val assessmentId: String? = null,
    val excerpt: String,
    val timestamp: Long,
    val quality: String // UNRATED, POSITIVE, NEGATIVE
)
