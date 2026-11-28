package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage entity for validated LLM assessments conforming to E15 and ARCHITECTURE.md section 13.
 */
@Entity(
    tableName = "assessment",
    foreignKeys = [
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
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("turn_id"),
        Index("recording_id"),
        Index("session_id"),
        Index("kind"),
        Index("created_at")
    ]
)
data class AssessmentEntity(
    @PrimaryKey
    val id: String,

    @ColumnInfo(name = "turn_id")
    val turnId: String? = null,

    @ColumnInfo(name = "recording_id")
    val recordingId: String? = null,

    @ColumnInfo(name = "session_id")
    val sessionId: String? = null,

    val kind: String, // "content" or "communication"

    @ColumnInfo(name = "rubric_id")
    val rubricId: String,

    @ColumnInfo(name = "rubric_version")
    val rubricVersion: String,

    @ColumnInfo(name = "pack_id")
    val packId: String,

    @ColumnInfo(name = "pack_version")
    val packVersion: String,

    @ColumnInfo(name = "prompt_version")
    val promptVersion: String,

    @ColumnInfo(name = "model_id")
    val modelId: String,

    @ColumnInfo(name = "sampling_parameters")
    val samplingParameters: String,

    @ColumnInfo(name = "evidence_json")
    val evidenceJson: String,

    val confidence: String, // "LOW", "MEDIUM", "HIGH"

    @ColumnInfo(name = "report_json")
    val reportJson: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
