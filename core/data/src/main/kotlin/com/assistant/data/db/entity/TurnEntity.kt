package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.assistant.domain.session.Turn
import com.assistant.domain.session.TurnRole

@Entity(
    tableName = "turn",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["session_id"]),
        Index(value = ["session_id", "turn_index"])
    ]
)
data class TurnEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "turn_index") val turnIndex: Int,
    @ColumnInfo(name = "role") val role: String,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "source_label") val sourceLabel: String? = null,
    @ColumnInfo(name = "recording_id") val recordingId: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Turn = Turn(
        id = id,
        sessionId = sessionId,
        turnIndex = turnIndex,
        role = TurnRole.valueOf(role),
        text = text,
        sourceLabel = sourceLabel,
        recordingId = recordingId,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(turn: Turn): TurnEntity = TurnEntity(
            id = turn.id,
            sessionId = turn.sessionId,
            turnIndex = turnIndex(turn),
            role = turn.role.name,
            text = turn.text,
            sourceLabel = turn.sourceLabel,
            recordingId = turn.recordingId,
            createdAt = turn.createdAt
        )

        private fun turnIndex(turn: Turn): Int = turn.turnIndex
    }
}
