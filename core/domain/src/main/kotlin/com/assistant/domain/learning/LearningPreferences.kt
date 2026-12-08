package com.assistant.domain.learning

import com.assistant.domain.common.DomainResult
import kotlinx.coroutines.flow.Flow

/**
 * The two learning tracks the user can prioritise (SPEC.md H1).
 */
enum class LearningTrack {
    COMMUNICATION,
    INTERVIEW
}

/**
 * Objectives the user can pick within a track (SPEC.md H1). Each belongs to exactly one track.
 * Which skills and activities an objective favours is defined by the activity catalog (M10 Task 3).
 */
enum class LearningObjective(val track: LearningTrack) {
    SPEAK_CLEARLY(LearningTrack.COMMUNICATION),
    STRUCTURE_ANSWERS(LearningTrack.COMMUNICATION),
    TECHNICAL_INTERVIEWS(LearningTrack.INTERVIEW),
    BEHAVIOURAL_STORIES(LearningTrack.INTERVIEW),
    REAL_WORLD_SCENARIOS(LearningTrack.INTERVIEW)
}

/**
 * One track's settings. [weightPercent] is this track's share of the priority split; the
 * enabled tracks' shares always add up to 100 and a disabled track's share is 0.
 */
data class TrackPreference(
    val track: LearningTrack,
    val enabled: Boolean,
    val weightPercent: Int,
    val objectives: Set<LearningObjective> = emptySet(),
    val preferredMinutes: Int = LearningPreferences.DEFAULT_MINUTES
)

/**
 * The user's learning priorities across both tracks (SPEC.md H1, ARCHITECTURE.md section 11).
 * Build changed values through [withWeight] and [withTrackEnabled] so the split stays valid.
 */
data class LearningPreferences(
    val communication: TrackPreference,
    val interview: TrackPreference
) {
    val tracks: List<TrackPreference> get() = listOf(communication, interview)

    fun forTrack(track: LearningTrack): TrackPreference = when (track) {
        LearningTrack.COMMUNICATION -> communication
        LearningTrack.INTERVIEW -> interview
    }

    /** Every rule this value breaks; empty when valid. */
    fun problems(): List<PreferenceProblem> {
        val problems = mutableListOf<PreferenceProblem>()
        if (communication.track != LearningTrack.COMMUNICATION || interview.track != LearningTrack.INTERVIEW) {
            problems += PreferenceProblem.TrackMismatch
        }
        if (tracks.none { it.enabled }) problems += PreferenceProblem.NoTrackEnabled
        for (pref in tracks) {
            if (pref.enabled && pref.weightPercent !in MIN_ENABLED_WEIGHT..MAX_WEIGHT) {
                problems += PreferenceProblem.WeightOutOfRange(pref.track, pref.weightPercent)
            }
            if (!pref.enabled && pref.weightPercent != 0) {
                problems += PreferenceProblem.DisabledTrackHasWeight(pref.track)
            }
            if (pref.weightPercent % WEIGHT_STEP != 0) {
                problems += PreferenceProblem.WeightNotInSteps(pref.track, pref.weightPercent)
            }
            pref.objectives.filter { it.track != pref.track }.forEach {
                problems += PreferenceProblem.ObjectiveInWrongTrack(it, pref.track)
            }
            if (pref.preferredMinutes !in ALLOWED_MINUTES) {
                problems += PreferenceProblem.MinutesNotAllowed(pref.track, pref.preferredMinutes)
            }
        }
        val enabledSum = tracks.filter { it.enabled }.sumOf { it.weightPercent }
        if (tracks.any { it.enabled } && enabledSum != MAX_WEIGHT) {
            problems += PreferenceProblem.WeightsDoNotAddUp(enabledSum)
        }
        return problems
    }

    val isValid: Boolean get() = problems().isEmpty()

    /**
     * Sets [track]'s share of the split. With both tracks enabled the other track takes the rest;
     * the value is rounded to the nearest step and kept within [MIN_ENABLED_WEIGHT]..(100 − that).
     * Does nothing when only one track is enabled (its share is always 100) or [track] is disabled.
     */
    fun withWeight(track: LearningTrack, percent: Int): LearningPreferences {
        if (!communication.enabled || !interview.enabled) return this
        val rounded = Math.round(percent / WEIGHT_STEP.toDouble()).toInt() * WEIGHT_STEP
        val clamped = rounded.coerceIn(MIN_ENABLED_WEIGHT, MAX_WEIGHT - MIN_ENABLED_WEIGHT)
        return replace(track) { it.copy(weightPercent = clamped) }
            .replace(other(track)) { it.copy(weightPercent = MAX_WEIGHT - clamped) }
    }

    /**
     * Turns [track] on or off. Turning one off gives the other 100; turning one on splits 50/50.
     * Turning off the last enabled track is refused (returns this unchanged): one must stay on.
     * Objectives are kept, so re-enabling restores them.
     */
    fun withTrackEnabled(track: LearningTrack, enabled: Boolean): LearningPreferences {
        val current = forTrack(track)
        if (current.enabled == enabled) return this
        return if (enabled) {
            replace(track) { it.copy(enabled = true, weightPercent = MAX_WEIGHT / 2) }
                .replace(other(track)) { it.copy(weightPercent = MAX_WEIGHT / 2) }
        } else {
            if (!forTrack(other(track)).enabled) return this
            replace(track) { it.copy(enabled = false, weightPercent = 0) }
                .replace(other(track)) { it.copy(weightPercent = MAX_WEIGHT) }
        }
    }

    fun withObjective(objective: LearningObjective, selected: Boolean): LearningPreferences =
        replace(objective.track) {
            it.copy(objectives = if (selected) it.objectives + objective else it.objectives - objective)
        }

    fun withPreferredMinutes(track: LearningTrack, minutes: Int): LearningPreferences =
        replace(track) { it.copy(preferredMinutes = minutes) }

    private fun replace(track: LearningTrack, change: (TrackPreference) -> TrackPreference) = when (track) {
        LearningTrack.COMMUNICATION -> copy(communication = change(communication))
        LearningTrack.INTERVIEW -> copy(interview = change(interview))
    }

    private fun other(track: LearningTrack) = when (track) {
        LearningTrack.COMMUNICATION -> LearningTrack.INTERVIEW
        LearningTrack.INTERVIEW -> LearningTrack.COMMUNICATION
    }

    companion object {
        const val WEIGHT_STEP = 10
        const val MIN_ENABLED_WEIGHT = 10
        const val MAX_WEIGHT = 100
        const val DEFAULT_MINUTES = 10
        val ALLOWED_MINUTES: List<Int> = listOf(5, 10, 15, 20, 30)

        /** Used until the user saves their own: both tracks on, split evenly, no objectives chosen. */
        val DEFAULT = LearningPreferences(
            communication = TrackPreference(LearningTrack.COMMUNICATION, enabled = true, weightPercent = 50),
            interview = TrackPreference(LearningTrack.INTERVIEW, enabled = true, weightPercent = 50)
        )
    }
}

/** A rule a [LearningPreferences] value breaks. */
sealed interface PreferenceProblem {
    data object TrackMismatch : PreferenceProblem
    data object NoTrackEnabled : PreferenceProblem
    data class WeightOutOfRange(val track: LearningTrack, val weightPercent: Int) : PreferenceProblem
    data class DisabledTrackHasWeight(val track: LearningTrack) : PreferenceProblem
    data class WeightNotInSteps(val track: LearningTrack, val weightPercent: Int) : PreferenceProblem
    data class WeightsDoNotAddUp(val enabledSum: Int) : PreferenceProblem
    data class ObjectiveInWrongTrack(val objective: LearningObjective, val track: LearningTrack) : PreferenceProblem
    data class MinutesNotAllowed(val track: LearningTrack, val minutes: Int) : PreferenceProblem
}

/**
 * Stores the user's learning priorities on the device (M10 Task 2).
 * Changing them never touches learning history.
 */
interface LearningPreferencesRepository {
    /** The saved preferences, or null when the user has never saved any (first-time state, SPEC.md H9). */
    fun observe(): Flow<LearningPreferences?>

    suspend fun get(): LearningPreferences?

    /** Saves [preferences] if valid; otherwise fails and stores nothing. */
    suspend fun save(preferences: LearningPreferences): DomainResult<Unit>
}
