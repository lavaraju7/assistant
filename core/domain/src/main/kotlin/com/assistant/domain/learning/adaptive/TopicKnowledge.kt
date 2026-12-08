package com.assistant.domain.learning.adaptive

import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillIntake
import com.assistant.domain.learning.SkillObservation

/**
 * Per-topic knowledge skills from interview content assessments (P2.4 Task 5, decision 57).
 * One observation per answer: skill `topic:<normalised topic>`, score the mean of the answer's
 * content bands. The usual provisional rule applies when the skill is computed.
 */
object TopicKnowledge {
    const val SKILL_PREFIX = "topic:"

    /** Lower case, single spaces, letters, digits and spaces only; blank stays blank. */
    fun normalise(topic: String): String =
        topic.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    fun skillId(topic: String): String? = normalise(topic).takeIf { it.isNotEmpty() }?.let { SKILL_PREFIX + it }

    /** The topic as shown: normalised, first letter upper case. */
    fun displayName(topic: String): String = normalise(topic).replaceFirstChar { it.uppercase() }

    /** A topic offered when starting an interview; [isWeak] when its AI rating is below 3 (A6). */
    data class Suggestion(val topic: String, val isWeak: Boolean, val level: Double?)

    /**
     * Topics the user has interviewed on: weak ones first (lowest rating first), then the rest by
     * how recently they were assessed. At most [limit].
     */
    fun suggestions(skills: List<Skill>, limit: Int = 6): List<Suggestion> {
        val weak = weakTopics(skills)
        val rest = skills.filter { it.category == SkillCategory.TOPIC_KNOWLEDGE && it !in weak }
            .sortedWith(compareByDescending<Skill> { it.lastAssessedAt }.thenBy { it.id })
        return (weak.map { Suggestion(it.name, true, it.level) } +
            rest.map { Suggestion(it.name, false, it.level.takeIf { _ -> !it.isProvisional }) }).take(limit)
    }

    /** Established topic skills rated below the review level, lowest first (AI opinion). */
    fun weakTopics(skills: List<Skill>): List<Skill> = skills
        .filter { it.category == SkillCategory.TOPIC_KNOWLEDGE && !it.isProvisional && (it.level ?: 5.0) < SkillIntake.WEAK_LEVEL }
        .sortedWith(compareBy<Skill> { it.level }.thenBy { it.id })

    /** Observation id; fixed per assessment so the back-fill never adds one twice. */
    fun observationId(assessmentId: String) = "$assessmentId:topic"

    fun observationFor(assessment: AssessmentRecord, sessionId: String, topic: String?): SkillObservation? {
        if (assessment.kind != AssessmentKind.CONTENT) return null
        val skillId = topic?.let(::skillId) ?: return null
        val notAssessable = assessment.report.notAssessable.toSet()
        val bands = assessment.report.dimensions.filter { it.key !in notAssessable && it.band in 1..5 }.map { it.band }
        if (bands.isEmpty()) return null
        val mean = bands.average()
        return SkillObservation(
            id = observationId(assessment.id),
            skillId = skillId,
            sessionId = sessionId,
            score = mean,
            timestamp = assessment.createdAtMs,
            evidence = "",
            turnId = assessment.turnId.ifBlank { null },
            isPositive = mean >= 3.0
        )
    }
}
