package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.practice.PracticeActivity

/**
 * A drill's target skills before and since it was first practised (SPEC AL5). An association,
 * not proof: many things change at once. Never used for ranking (decision 59).
 */
data class DrillEffect(
    val activityId: String,
    val attempts: Int,
    val beforeMean: Double,
    val beforeCount: Int,
    val sinceMean: Double,
    val sinceCount: Int
) {
    val change: Double get() = sinceMean - beforeMean
}

/** P2.4 Task 7. */
object ExerciseEffect {
    const val MIN_ATTEMPTS = 3
    const val MIN_OBSERVATIONS = 3
    const val BEFORE_WINDOW_DAYS = 14

    fun compute(
        activities: List<PracticeActivity>,
        attempts: List<ExerciseAttempt>,
        observations: List<SkillObservation>
    ): List<DrillEffect> = activities.mapNotNull { activity ->
        val exerciseId = activity.exerciseId ?: return@mapNotNull null
        val own = attempts.filter { it.exerciseId == exerciseId }
        if (own.size < MIN_ATTEMPTS) return@mapNotNull null
        val first = own.minOf { it.completedAt }
        val targets = activity.targetSkills.toSet()
        val relevant = observations.filter { it.skillId in targets }
        val before = relevant.filter { it.timestamp < first && it.timestamp >= first - BEFORE_WINDOW_DAYS * ReviewCard.DAY_MS }
        val since = relevant.filter { it.timestamp >= first }
        if (before.size < MIN_OBSERVATIONS || since.size < MIN_OBSERVATIONS) return@mapNotNull null
        DrillEffect(activity.id, own.size, before.map { it.score }.average(), before.size, since.map { it.score }.average(), since.size)
    }.sortedBy { it.activityId }
}
