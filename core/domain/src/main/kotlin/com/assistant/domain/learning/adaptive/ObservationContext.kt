package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType

/**
 * The situation an observation came from (P2.4, decision 55), derived from its session; nothing
 * extra is stored. [key] names the situation for weak-spot grouping and matches
 * [PracticeActivity.contextKey].
 */
data class ObservationContext(
    val type: SessionType,
    /** Drill id for practice, null for chat (and for old interview sessions, which have no drill). */
    val activity: String?
) {
    val key: String get() = if (activity == null) type.name else "${type.name}:$activity"

    companion object {
        fun of(session: Session) = ObservationContext(
            type = session.type,
            activity = when (session.type) {
                SessionType.CHAT -> null
                SessionType.PRACTICE -> session.mode.lowercase()
                SessionType.INTERVIEW -> null
            }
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
    }
