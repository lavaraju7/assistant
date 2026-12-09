package com.assistant.domain.learning

import com.assistant.domain.common.LearningTrack
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import kotlin.math.roundToInt

/**
 * One track's progress (SPEC.md H5). [level] is the mean 1–5 AI rating of the track's established
 * skills, or null when none is established yet. Practice done ([activitiesCompleted]) is counted
 * separately from measured skill and never raises [level].
 */
data class TrackProgress(
    val track: LearningTrack,
    val enabled: Boolean,
    val level: Double?,
    val establishedSkills: Int,
    val provisionalSkills: Int,
    val sessionsAssessed: Int,
    val activitiesCompleted: Int
) {
    val hasData: Boolean get() = level != null
}

/** Interview progress for one mode, from observations made in sessions of that mode. */
data class ModeProgress(val mode: InterviewMode, val level: Double?, val sessionsAssessed: Int)

/** Combined progress (SPEC.md H6). */
sealed interface CombinedProgress {
    /** No enabled track has an established skill yet: show nothing, not zero. */
    data object Hidden : CombinedProgress

    /**
     * Priority-weighted mean over [includedTracks]. [isProvisional] when an enabled track has no data
     * yet and so is left out.
     */
    data class Shown(val level: Double, val includedTracks: Set<LearningTrack>, val isProvisional: Boolean) :
        CombinedProgress
}

data class ProgressOverview(
    val communication: TrackProgress,
    val interview: TrackProgress,
    val interviewByMode: List<ModeProgress>,
    val combined: CombinedProgress
)

/**
 * Computes the Home and dashboard progress figures (M10 Task 5, ARCHITECTURE.md section 11
 * "Progress aggregation", decision 23). Pure and deterministic.
 *
 * AI-judged categories only: speech metrics are measured values and are never averaged into a
 * band (Hard Rule 5). Provisional skills never count (Hard Rule 6).
 */
object ProgressAggregator {

    fun categoriesFor(track: LearningTrack): Set<SkillCategory> = when (track) {
        LearningTrack.COMMUNICATION -> setOf(SkillCategory.COMMUNICATION)
        LearningTrack.INTERVIEW -> setOf(SkillCategory.INTERVIEW_CONTENT, SkillCategory.TOPIC_KNOWLEDGE)
    }

    fun overview(
        preferences: LearningPreferences,
        skills: List<Skill>,
        observations: List<SkillObservation>,
        sessions: List<Session>,
        exerciseAttempts: List<ExerciseAttempt>,
        activities: List<PracticeActivity>
    ): ProgressOverview {
        val completed = completedByTrack(sessions, exerciseAttempts, activities)
        val communication = trackProgress(LearningTrack.COMMUNICATION, preferences, skills, observations, completed)
        val interview = trackProgress(LearningTrack.INTERVIEW, preferences, skills, observations, completed)
        return ProgressOverview(
            communication = communication,
            interview = interview,
            interviewByMode = interviewByMode(skills, observations, sessions),
            combined = combined(listOf(communication, interview), preferences)
        )
    }

    /** Σ wₜ·vₜ / Σ wₜ over enabled tracks with data; weights are the tracks' shares of the split. */
    fun combined(tracks: List<TrackProgress>, preferences: LearningPreferences): CombinedProgress {
        val enabled = tracks.filter { it.enabled }
        val withData = enabled.filter { it.hasData }
        if (withData.isEmpty()) return CombinedProgress.Hidden
        val weights = withData.associate { it.track to preferences.forTrack(it.track).weightPercent.toDouble() }
        val totalWeight = weights.values.sum()
        val level = withData.sumOf { weights.getValue(it.track) * it.level!! } / totalWeight
        return CombinedProgress.Shown(
            level = round2(level),
            includedTracks = withData.map { it.track }.toSet(),
            isProvisional = withData.size < enabled.size
        )
    }

    private fun trackProgress(
        track: LearningTrack,
        preferences: LearningPreferences,
        skills: List<Skill>,
        observations: List<SkillObservation>,
        completed: Map<LearningTrack, Int>
    ): TrackProgress {
        val trackSkills = skills.filter { it.category in categoriesFor(track) }
        val established = trackSkills.filter { !it.isProvisional && it.level != null }
        val skillIds = trackSkills.map { it.id }.toSet()
        return TrackProgress(
            track = track,
            enabled = preferences.forTrack(track).enabled,
            level = established.takeIf { it.isNotEmpty() }?.let { list -> round2(list.map { it.level!! }.average()) },
            establishedSkills = established.size,
            provisionalSkills = trackSkills.size - established.size,
            sessionsAssessed = observations.filter { it.skillId in skillIds }.map { it.sessionId }.distinct().size,
            activitiesCompleted = completed[track] ?: 0
        )
    }

    /**
     * Each skill is re-rated from only the observations made in sessions of that mode, with the
     * same provisional rule, so a mode needs its own evidence before it shows a level.
     */
    private fun interviewByMode(
        skills: List<Skill>,
        observations: List<SkillObservation>,
        sessions: List<Session>
    ): List<ModeProgress> {
        val interviewSkills = skills.filter { it.category in categoriesFor(LearningTrack.INTERVIEW) }.associateBy { it.id }
        val modeBySession = sessions.filter { it.type == SessionType.INTERVIEW }.associate { it.id to it.mode.lowercase() }
        return InterviewMode.entries.map { mode ->
            val modeObservations = observations.filter {
                it.skillId in interviewSkills && modeBySession[it.sessionId] == mode.name.lowercase()
            }
            val levels = modeObservations.groupBy { it.skillId }.mapNotNull { (skillId, obs) ->
                val skill = interviewSkills.getValue(skillId)
                LearningEngine.computeSkillStatus(skillId, skill.category, skill.name, obs).level
            }
            ModeProgress(
                mode = mode,
                level = levels.takeIf { it.isNotEmpty() }?.let { round2(it.average()) },
                sessionsAssessed = modeObservations.map { it.sessionId }.distinct().size
            )
        }
    }

    /** Drills from exercise attempts, conversations from chat sessions, interviews from interview sessions. */
    private fun completedByTrack(
        sessions: List<Session>,
        attempts: List<ExerciseAttempt>,
        activities: List<PracticeActivity>
    ): Map<LearningTrack, Int> {
        val drillTrack = activities.mapNotNull { a -> a.exerciseId?.let { it to a.track } }.toMap()
        val counts = mutableMapOf<LearningTrack, Int>()
        attempts.forEach { attempt ->
            drillTrack[attempt.exerciseId]?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
        sessions.filter { it.status != SessionStatus.CANCELLED }.forEach { session ->
            val track = when (session.type) {
                SessionType.CHAT -> LearningTrack.COMMUNICATION
                SessionType.INTERVIEW -> LearningTrack.INTERVIEW
                SessionType.PRACTICE -> null // counted through its exercise attempt
            }
            track?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
        return counts
    }

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
