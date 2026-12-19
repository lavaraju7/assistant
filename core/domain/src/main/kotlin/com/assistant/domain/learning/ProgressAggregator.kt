package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import kotlin.math.roundToInt

/**
 * One focus area's progress (SPEC.md CC2, H5). [level] is the mean 1–5 AI rating of the area's
 * established skills, or null when none is established yet. Practice done ([activitiesCompleted]) is
 * counted separately from measured skill and never raises [level].
 */
data class AreaProgress(
    val area: FocusArea,
    val enabled: Boolean,
    val level: Double?,
    val establishedSkills: Int,
    val provisionalSkills: Int,
    val sessionsAssessed: Int,
    val activitiesCompleted: Int
) {
    val hasData: Boolean get() = level != null
}

/** Combined progress (SPEC.md H6). */
sealed interface CombinedProgress {
    /** No enabled area has an established skill yet: show nothing, not zero. */
    data object Hidden : CombinedProgress

    /**
     * Priority-weighted mean over [includedAreas]. [isProvisional] when an enabled area has no data
     * yet and so is left out.
     */
    data class Shown(val level: Double, val includedAreas: Set<FocusArea>, val isProvisional: Boolean) :
        CombinedProgress
}

data class ProgressOverview(
    /** One entry per [FocusArea], in enum order. */
    val areas: List<AreaProgress>,
    val combined: CombinedProgress
) {
    fun forArea(area: FocusArea): AreaProgress = areas.first { it.area == area }
}

/**
 * Computes the Home and dashboard progress figures (M10 Task 5, ARCHITECTURE.md section 11
 * "Progress aggregation", decisions 23 and 89). Pure and deterministic.
 *
 * AI-judged skills only: speech metrics are measured values and are never averaged into a band
 * (Hard Rule 5). Provisional skills never count (Hard Rule 6).
 */
object ProgressAggregator {

    /** The AI-rated communication skills that make up [area]. */
    fun skillsFor(area: FocusArea, skills: List<Skill>): List<Skill> =
        skills.filter { it.category == SkillCategory.COMMUNICATION && it.id in area.dimensions }

    fun overview(
        preferences: LearningPreferences,
        skills: List<Skill>,
        observations: List<SkillObservation>,
        sessions: List<Session>,
        exerciseAttempts: List<ExerciseAttempt>,
        activities: List<PracticeActivity>
    ): ProgressOverview {
        val completed = completedByArea(sessions, exerciseAttempts, activities)
        val areas = FocusArea.entries.map { areaProgress(it, preferences, skills, observations, completed) }
        return ProgressOverview(areas = areas, combined = combined(areas, preferences))
    }

    /** Σ wₐ·vₐ / Σ wₐ over enabled areas with data; weights are the areas' shares of the split. */
    fun combined(areas: List<AreaProgress>, preferences: LearningPreferences): CombinedProgress {
        val enabled = areas.filter { it.enabled }
        val withData = enabled.filter { it.hasData }
        if (withData.isEmpty()) return CombinedProgress.Hidden
        val weights = withData.associate { it.area to preferences.forArea(it.area).weightPercent.toDouble() }
        val totalWeight = weights.values.sum()
        val level = withData.sumOf { weights.getValue(it.area) * it.level!! } / totalWeight
        return CombinedProgress.Shown(
            level = round2(level),
            includedAreas = withData.map { it.area }.toSet(),
            isProvisional = withData.size < enabled.size
        )
    }

    private fun areaProgress(
        area: FocusArea,
        preferences: LearningPreferences,
        skills: List<Skill>,
        observations: List<SkillObservation>,
        completed: Map<FocusArea, Int>
    ): AreaProgress {
        val areaSkills = skillsFor(area, skills)
        val established = areaSkills.filter { !it.isProvisional && it.level != null }
        val skillIds = areaSkills.map { it.id }.toSet()
        return AreaProgress(
            area = area,
            enabled = preferences.forArea(area).enabled,
            level = established.takeIf { it.isNotEmpty() }?.let { list -> round2(list.map { it.level!! }.average()) },
            establishedSkills = established.size,
            provisionalSkills = areaSkills.size - established.size,
            sessionsAssessed = observations.filter { it.skillId in skillIds }.map { it.sessionId }.distinct().size,
            activitiesCompleted = completed[area] ?: 0
        )
    }

    /** Drills from exercise attempts, conversations from chat sessions (counted for the conversation's area). */
    private fun completedByArea(
        sessions: List<Session>,
        attempts: List<ExerciseAttempt>,
        activities: List<PracticeActivity>
    ): Map<FocusArea, Int> {
        val drillArea = activities.mapNotNull { a -> a.exerciseId?.let { it to a.area } }.toMap()
        val chatArea = activities.firstOrNull { it.type == ActivityType.CONVERSATION }?.area
        val counts = mutableMapOf<FocusArea, Int>()
        attempts.forEach { attempt ->
            drillArea[attempt.exerciseId]?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
        if (chatArea != null) {
            val chats = sessions.count { it.type == SessionType.CHAT && it.status != SessionStatus.CANCELLED }
            if (chats > 0) counts[chatArea] = (counts[chatArea] ?: 0) + chats
        }
        return counts
    }

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
