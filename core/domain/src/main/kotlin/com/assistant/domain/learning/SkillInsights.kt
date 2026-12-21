package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeActivity

/** How far a noticed skill's rating can be trusted, from how much stands behind it. */
enum class Confidence { LOW, MODERATE, HIGH }

/**
 * What stands behind a noticed skill, all counted from stored observations.
 *
 * [weakCount] is the number of reviewed answers that scored below the review pass score
 * (`isPositive == false`), out of [observationCount]. [confidence] is null while the skill is
 * provisional: one answer never rates a skill (hard rule 6).
 */
data class SkillEvidenceSummary(
    val observationCount: Int,
    val sessionCount: Int,
    val weakCount: Int,
    val confidence: Confidence?
)

/** The evidence for a noticed skill and, when the data points to a weak spot, one practice to try. */
data class SkillInsight(val evidence: SkillEvidenceSummary, val suggestedActivity: PracticeActivity?)

/**
 * Turns a noticed skill and its observations into what the Profile shows: how many answers and
 * sessions stand behind it, how confident the app can be, and what to practise (PLAN.md U5c).
 *
 * Confidence is the app's own measure of how stable the rating is, never a figure the model gave. The
 * thresholds below are product choices recorded in ARCHITECTURE.md decision 133 for the owner to
 * review; they live here and nowhere else.
 */
object SkillInsights {
    /** High: many answers over many sessions that agree with each other. */
    const val HIGH_MIN_OBSERVATIONS = 8
    const val HIGH_MIN_SESSIONS = 4
    const val HIGH_MAX_SPREAD = 0.75

    /** Moderate: enough to rely on, not yet settled. Scattered scores cannot be better than low. */
    const val MODERATE_MIN_OBSERVATIONS = 5
    const val MODERATE_MIN_SESSIONS = 3
    const val MODERATE_MAX_SPREAD = 1.25

    /** Null for a provisional skill, which has no rating to be confident in. */
    fun confidence(skill: Skill): Confidence? {
        if (skill.isProvisional || skill.level == null) return null
        return when {
            skill.observationCount >= HIGH_MIN_OBSERVATIONS &&
                skill.sessionCount >= HIGH_MIN_SESSIONS &&
                skill.spread <= HIGH_MAX_SPREAD -> Confidence.HIGH
            skill.observationCount >= MODERATE_MIN_OBSERVATIONS &&
                skill.sessionCount >= MODERATE_MIN_SESSIONS &&
                skill.spread <= MODERATE_MAX_SPREAD -> Confidence.MODERATE
            else -> Confidence.LOW
        }
    }

    fun summarise(skill: Skill, observations: List<SkillObservation>): SkillEvidenceSummary =
        SkillEvidenceSummary(
            observationCount = observations.size,
            sessionCount = observations.map { it.sessionId }.distinct().size,
            weakCount = observations.count { !it.isPositive },
            confidence = confidence(skill)
        )

    /**
     * A practice for a weak spot: only for a rated, kept skill where a reviewed answer fell short or
     * the trend is regressing, and only from activities that declare they train the skill. One that
     * needs no model is preferred, so the suggestion can always be started. Null when none applies,
     * never a made-up suggestion.
     */
    fun suggestedActivity(skill: Skill, evidence: SkillEvidenceSummary, activities: List<PracticeActivity>): PracticeActivity? {
        if (evidence.confidence == null || skill.isDismissed) return null
        if (evidence.weakCount == 0 && skill.trend != SkillTrend.REGRESSING) return null
        val trains = activities.filter { skill.id in it.targetSkills }
        return trains.firstOrNull { it.requiredModelRoles.isEmpty() } ?: trains.firstOrNull()
    }

    fun of(skill: Skill, observations: List<SkillObservation>, activities: List<PracticeActivity>): SkillInsight {
        val evidence = summarise(skill, observations)
        return SkillInsight(evidence, suggestedActivity(skill, evidence, activities))
    }
}
