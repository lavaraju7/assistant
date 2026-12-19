package com.assistant.domain.session

enum class SessionType {
    CHAT,
    PRACTICE,
    /** Only old sessions: interviews were removed on 2026-12-19; they stay as read-only history (SPEC.md CC3). */
    INTERVIEW
}

enum class SessionStatus {
    ACTIVE,
    COMPLETED,
    CANCELLED
}

enum class TurnRole {
    USER,
    ASSISTANT,
    SYSTEM
}

data class Session(
    val id: String,
    val type: SessionType,
    val mode: String,
    val packId: String? = null,
    val packVersion: String? = null,
    val stateJson: String? = null,
    val summary: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE
)

data class Turn(
    val id: String,
    val sessionId: String,
    val turnIndex: Int,
    val role: TurnRole,
    val text: String,
    val sourceLabel: String? = null,
    val recordingId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
