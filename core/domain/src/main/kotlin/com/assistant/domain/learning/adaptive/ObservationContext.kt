package com.assistant.domain.learning.adaptive

import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType

/**
 * The situation an observation came from (P2.4, decision 55), derived from its session; nothing
 * extra is stored. [key] names the situation for weak-spot grouping and matches
 * [PracticeActivity.contextKey]. Difficulty is kept apart from [key] so situations are not split
 * into groups too small to judge; [DifficultyRange] uses it instead.
 */
data class ObservationContext(
    val type: SessionType,
    /** Drill id for practice, interview mode (lower case) for interviews, null for chat. */
    val activity: String?,
    val difficulty: InterviewDifficulty? = null
) {
    val key: String get() = if (activity == null) type.name else "${type.name}:$activity"

    companion object {
        fun of(session: Session, difficulty: InterviewDifficulty? = null) = ObservationContext(
            type = session.type,
            activity = when (session.type) {
                SessionType.CHAT -> null
                SessionType.PRACTICE, SessionType.INTERVIEW -> session.mode.lowercase()
            },
            difficulty = difficulty
        )

        /** Each observation's context; observations whose session is unknown are left out. */
        fun resolve(observations: List<SkillObservation>, sessionsById: Map<String, Session>): Map<String, ObservationContext> =
            observations.mapNotNull { obs -> sessionsById[obs.sessionId]?.let { obs.id to of(it) } }.toMap()
    }
}

/** The situation an activity puts the user in, in the same terms as [ObservationContext.key]. */
val PracticeActivity.contextKey: String
    get() = when (type) {
        ActivityType.DRILL -> "${SessionType.PRACTICE.name}:${exerciseId.orEmpty().lowercase()}"
        ActivityType.CONVERSATION -> SessionType.CHAT.name
        ActivityType.INTERVIEW -> "${SessionType.INTERVIEW.name}:${interviewMode?.name.orEmpty().lowercase()}"
    }
