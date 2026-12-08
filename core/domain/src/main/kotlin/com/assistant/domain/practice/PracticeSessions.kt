package com.assistant.domain.practice

import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType

/**
 * Each analysed practice recording gets its own completed PRACTICE session (M10 Task 3a), so its
 * assessments and skill observations belong to a session like chat and interview answers do.
 * The session id is derived from the recording id here and nowhere else.
 */
object PracticeSessions {
    private const val PREFIX = "practice-"

    fun sessionIdFor(recordingId: String): String = PREFIX + recordingId

    /** The recording id for a practice session id, or null if [sessionId] is not one. */
    fun recordingIdFor(sessionId: String): String? =
        sessionId.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.ifBlank { null }

    fun create(recordingId: String, exerciseId: String, startedAt: Long, endedAt: Long): Session = Session(
        id = sessionIdFor(recordingId),
        type = SessionType.PRACTICE,
        mode = exerciseId,
        startedAt = startedAt,
        endedAt = endedAt,
        status = SessionStatus.COMPLETED
    )
}
