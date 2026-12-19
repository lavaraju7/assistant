package com.assistant.domain.session

/**
 * Picks the session Home offers under "Continue learning" (M10 Task 6, SPEC.md H7): the latest
 * chat. Practice sessions are never resumable (each is a finished recording) and old interview
 * sessions are read-only history (SPEC.md CC3). Cancelled sessions are skipped. Among equals, the
 * most recently started wins, then the larger id.
 */
object ResumableSessions {

    fun mostRecent(sessions: List<Session>): Session? =
        sessions.filter { it.type == SessionType.CHAT && it.status != SessionStatus.CANCELLED }
            .sortedWith(compareByDescending<Session> { it.startedAt }.thenByDescending { it.id })
            .firstOrNull()
}
