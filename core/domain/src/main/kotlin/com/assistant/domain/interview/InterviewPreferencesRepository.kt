package com.assistant.domain.interview

/**
 * Remembers the user's interview choices between sessions (P2.5, IS1 and IS6).
 *
 * The style is kept per session mode (an interview mode in lower case or a loop id), so a
 * user can prefer a strict interviewer for technical rounds and a mentor for behavioural ones.
 * Delete-everything calls [reset].
 */
interface InterviewPreferencesRepository {
    suspend fun styleFor(sessionMode: String): InterviewerStyle?

    suspend fun setStyle(sessionMode: String, style: InterviewerStyle?)

    /** Whether the live coach runs while answering aloud in an interview. Off by default. */
    suspend fun liveCoachInInterviews(): Boolean

    suspend fun setLiveCoachInInterviews(enabled: Boolean)

    suspend fun reset()
}
