package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.session.Session

/** A skill that is weaker in one situation than elsewhere (SPEC AL1). An AI judgment. */
data class ContextWeakness(
    val skillId: String,
    val skillName: String,
    val context: ObservationContext,
    val contextMean: Double,
    val elsewhereMean: Double,
    val contextObservations: Int,
    val contextSessions: Int
)

/**
 * Weak spots by situation (P2.4 Task 3, decision 56). For each established, AI-judged skill:
 * a situation with at least [minObservations] observations from at least [minSessions] sessions,
 * whose mean is at most [maxMean] and at least [minGap] bands below the same skill's mean in
 * other situations (which also needs [minObservations]). One bad session can never qualify
 * (Hard Rule 6). Speech metrics are measured values, not bands, and are left out.
 */
object ContextWeaknesses {
    const val MIN_OBSERVATIONS = 3
    const val MIN_SESSIONS = 2
    const val MAX_MEAN = 3.0
    const val MIN_GAP = 1.0

    /** [find] with each observation's situation taken from its session. */
    fun from(skills: List<Skill>, observations: List<SkillObservation>, sessions: List<Session>): List<ContextWeakness> =
        find(skills, observations, ObservationContext.resolve(observations, sessions.associateBy { it.id }))

    fun find(
        skills: List<Skill>,
        observations: List<SkillObservation>,
        contexts: Map<String, ObservationContext>
    ): List<ContextWeakness> {
        val established = skills.filter { !it.isProvisional && it.category != SkillCategory.SPEECH }.associateBy { it.id }
        val result = mutableListOf<ContextWeakness>()
        for ((skillId, skillObs) in observations.filter { it.skillId in established }.groupBy { it.skillId }) {
            val withContext = skillObs.mapNotNull { obs -> contexts[obs.id]?.let { it to obs } }
            val byKey = withContext.groupBy({ it.first.key }, { it })
            for ((key, inContext) in byKey) {
                val here = inContext.map { it.second }
                val elsewhere = withContext.filter { it.first.key != key }.map { it.second }
                if (here.size < MIN_OBSERVATIONS || elsewhere.size < MIN_OBSERVATIONS) continue
                val sessions = here.map { it.sessionId }.distinct().size
                if (sessions < MIN_SESSIONS) continue
                val hereMean = here.map { it.score }.average()
                val elsewhereMean = elsewhere.map { it.score }.average()
                if (hereMean <= MAX_MEAN && elsewhereMean - hereMean >= MIN_GAP) {
                    result += ContextWeakness(
                        skillId, established.getValue(skillId).name, inContext.first().first.copy(difficulty = null),
                        hereMean, elsewhereMean, here.size, sessions
                    )
                }
            }
        }
        return result.sortedWith(compareByDescending<ContextWeakness> { it.elsewhereMean - it.contextMean }.thenBy { it.skillId })
    }
}
