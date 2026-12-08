package com.assistant.domain.session

/**
 * Picks the session Home offers under "Continue learning" (M10 Task 6, SPEC.md H7).
 *
 * An unfinished interview comes first, because it has a question waiting. Otherwise the latest
 * chat. Practice sessions are never resumable: each one is a finished recording. Cancelled
 * sessions are skipped. Among equals, the most recently started wins, then the larger id.
 */
object ResumableSessions {

    /**
     * @param isInterviewAwaitingAnswer whether an interview session still has a question waiting
     *   (`InterviewEngine.isAwaitingAnswer`).
     */
    fun mostRecent(sessions: List<Session>, isInterviewAwaitingAnswer: (Session) -> Boolean): Session? {
        val live = sessions.filter { it.status != SessionStatus.CANCELLED }
        val newestFirst = compareByDescending<Session> { it.startedAt }.thenByDescending { it.id }
        // Newest first, then stop at the first waiting one: decoding every interview's state is
        // the costly part (O8).
        return live.filter { it.type == SessionType.INTERVIEW }
            .sortedWith(newestFirst).firstOrNull(isInterviewAwaitingAnswer)
            ?: live.filter { it.type == SessionType.CHAT }.sortedWith(newestFirst).firstOrNull()
    }
}
