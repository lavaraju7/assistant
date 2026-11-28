package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType

@Entity(tableName = "session")
data class SessionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "type") val type: String,
    @ColumnInfo(name = "mode") val mode: String,
    @ColumnInfo(name = "pack_id") val packId: String? = null,
    @ColumnInfo(name = "pack_version") val packVersion: String? = null,
    @ColumnInfo(name = "state_json") val stateJson: String? = null,
    @ColumnInfo(name = "summary") val summary: String? = null,
    @ColumnInfo(name = "started_at") val startedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "ended_at") val endedAt: Long? = null,
    @ColumnInfo(name = "status") val status: String = "ACTIVE"
) {
    fun toDomain(): Session = Session(
        id = id,
        type = SessionType.valueOf(type),
        mode = mode,
        packId = packId,
        packVersion = packVersion,
        stateJson = stateJson,
        summary = summary,
        startedAt = startedAt,
        endedAt = endedAt,
        status = SessionStatus.valueOf(status)
    )

    companion object {
        fun fromDomain(session: Session): SessionEntity = SessionEntity(
            id = session.id,
            type = session.type.name,
            mode = session.mode,
            packId = session.packId,
            packVersion = session.packVersion,
            stateJson = session.stateJson,
            summary = session.summary,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            status = session.status.name
        )
    }
}
