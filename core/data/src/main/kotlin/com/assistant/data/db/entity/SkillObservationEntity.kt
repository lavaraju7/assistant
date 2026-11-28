package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage entity for individual skill observations (F10.1, F10.4).
 */
@Entity(
    tableName = "skill_observation",
    foreignKeys = [
        ForeignKey(
            entity = SkillEntity::class,
            parentColumns = ["id"],
            childColumns = ["skill_id"],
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
        )
    ],
    indices = [
        Index("skill_id"),
        Index("session_id"),
        Index("turn_id"),
        Index("recording_id"),
        Index("timestamp")
    ]
)
data class SkillObservationEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "skill_id")
    val skillId: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "turn_id")
    val turnId: String? = null,
    @ColumnInfo(name = "recording_id")
    val recordingId: String? = null,
    val score: Double,
    val timestamp: Long,
    val evidence: String,
    @ColumnInfo(name = "is_positive")
    val isPositive: Boolean
)
