package com.assistant.domain.learning

import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType

/** Where the user stands with one activity (PLAN.md U4b). A fact about their history, not a score. */
enum class ActivityStatus {
    /** Never done. */
    NEW,

    /** Done before, and a review card for one of its skills is due. */
    DUE_FOR_REVISION,

    /** Done before, nothing due. */
    DONE
}

data class ActivityProgress(
    val status: ActivityStatus,
    /** When it was last done, or null for [ActivityStatus.NEW]. */
    val lastPractisedAtMs: Long?
) {
    /** Whole 24-hour periods since [lastPractisedAtMs] at [nowMs]; null for a new activity; never negative. */
    fun daysSince(nowMs: Long): Int? = lastPractisedAtMs?.let { ((nowMs - it).coerceAtLeast(0L) / ReviewCard.DAY_MS).toInt() }
}

object ActivityProgressRules {

    /**
     * A drill counts as done when an exercise attempt names it; the conversation when a chat session
     * exists. It is due for revision when a review card for any of its target skills has come due.
     */
    fun of(
        activity: PracticeActivity,
        attempts: List<ExerciseAttempt>,
        reviewCards: List<ReviewCard>,
        sessions: List<Session>,
        nowMs: Long
    ): ActivityProgress {
        val last = when (activity.type) {
            ActivityType.DRILL -> attempts.filter { it.exerciseId == activity.exerciseId }.maxOfOrNull { it.completedAt }
            ActivityType.CONVERSATION -> sessions.filter { it.type == SessionType.CHAT }.maxOfOrNull { it.endedAt ?: it.startedAt }
        } ?: return ActivityProgress(ActivityStatus.NEW, null)
        val due = reviewCards.any { it.skillId in activity.targetSkills && it.nextReviewDue <= nowMs }
        return ActivityProgress(if (due) ActivityStatus.DUE_FOR_REVISION else ActivityStatus.DONE, last)
    }
}
