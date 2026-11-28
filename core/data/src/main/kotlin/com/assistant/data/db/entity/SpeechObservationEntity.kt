package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "speech_observation",
    foreignKeys = [
        ForeignKey(
            entity = SpeechReportEntity::class,
            parentColumns = ["id"],
            childColumns = ["report_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("report_id")
    ]
)
data class SpeechObservationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "report_id")
    val reportId: String,

    @ColumnInfo(name = "start_ms")
    val startMs: Long,

    @ColumnInfo(name = "end_ms")
    val endMs: Long,

    @ColumnInfo(name = "kind")
    val kind: String,

    @ColumnInfo(name = "metric_key")
    val metricKey: String,

    @ColumnInfo(name = "text")
    val text: String
)
