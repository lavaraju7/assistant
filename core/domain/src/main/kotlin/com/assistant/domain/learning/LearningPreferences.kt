package com.assistant.domain.learning

import com.assistant.domain.common.DomainResult
import com.assistant.domain.common.FocusArea
import com.assistant.domain.common.LearningObjective
import kotlinx.coroutines.flow.Flow

/**
 * One focus area's settings. [weightPercent] is this area's share of the priority split; the
 * enabled areas' shares always add up to 100 and a disabled area's share is 0.
 */
data class AreaPreference(
    val area: FocusArea,
    val enabled: Boolean,
    val weightPercent: Int,
    val objectives: Set<LearningObjective> = emptySet(),
    val preferredMinutes: Int = LearningPreferences.DEFAULT_MINUTES
)

/**
 * The user's learning priorities across the four focus areas (SPEC.md CC1, ARCHITECTURE.md
 * section 11). Build changed values through [withWeight] and [withAreaEnabled] so the split stays
 * valid. [areas] holds exactly one entry per [FocusArea], in enum order.
 */
data class LearningPreferences(val areas: List<AreaPreference>) {

    fun forArea(area: FocusArea): AreaPreference = areas.first { it.area == area }

    /** Every rule this value breaks; empty when valid. */
    fun problems(): List<PreferenceProblem> {
        val problems = mutableListOf<PreferenceProblem>()
        if (areas.map { it.area } != FocusArea.entries) problems += PreferenceProblem.AreaSetMismatch
        if (areas.none { it.enabled }) problems += PreferenceProblem.NoAreaEnabled
        for (pref in areas) {
            if (pref.enabled && pref.weightPercent !in MIN_ENABLED_WEIGHT..MAX_WEIGHT) {
                problems += PreferenceProblem.WeightOutOfRange(pref.area, pref.weightPercent)
            }
            if (!pref.enabled && pref.weightPercent != 0) {
                problems += PreferenceProblem.DisabledAreaHasWeight(pref.area)
            }
            if (pref.weightPercent % WEIGHT_STEP != 0) {
                problems += PreferenceProblem.WeightNotInSteps(pref.area, pref.weightPercent)
            }
            pref.objectives.filter { it.area != pref.area }.forEach {
                problems += PreferenceProblem.ObjectiveInWrongArea(it, pref.area)
            }
            if (pref.preferredMinutes !in ALLOWED_MINUTES) {
                problems += PreferenceProblem.MinutesNotAllowed(pref.area, pref.preferredMinutes)
            }
        }
        val enabledSum = areas.filter { it.enabled }.sumOf { it.weightPercent }
        if (areas.any { it.enabled } && enabledSum != MAX_WEIGHT) {
            problems += PreferenceProblem.WeightsDoNotAddUp(enabledSum)
        }
        return problems
    }

    val isValid: Boolean get() = problems().isEmpty()

    /**
     * Sets [area]'s share of the split. The other enabled areas share the rest in proportion to
     * what they had, each keeping at least [MIN_ENABLED_WEIGHT]. The value is rounded to the nearest
     * step and kept where the others can still have their minimum. Does nothing when [area] is
     * disabled or is the only enabled area (its share is always 100).
     */
    fun withWeight(area: FocusArea, percent: Int): LearningPreferences {
        val current = forArea(area)
        val others = areas.filter { it.enabled && it.area != area }
        if (!current.enabled || others.isEmpty()) return this
        val units = Math.round(percent / WEIGHT_STEP.toDouble()).toInt()
            .coerceIn(MIN_UNITS, TOTAL_UNITS - MIN_UNITS * others.size)
        val shares = distribute(TOTAL_UNITS - units, others.map { it.weightPercent / WEIGHT_STEP })
        val newWeights = others.map { it.area }.zip(shares).toMap() + (area to units)
        return withWeights(newWeights)
    }

    /**
     * Turns [area] on or off. Turning one on gives it an equal share (rounded down to a step) and the
     * others keep their proportions; turning one off gives its share to the others in proportion.
     * Turning off the last enabled area is refused (returns this unchanged): one must stay on.
     * Objectives are kept, so re-enabling restores them.
     */
    fun withAreaEnabled(area: FocusArea, enabled: Boolean): LearningPreferences {
        val current = forArea(area)
        if (current.enabled == enabled) return this
        val others = areas.filter { it.enabled && it.area != area }
        if (!enabled && others.isEmpty()) return this
        val weights: Map<FocusArea, Int> = if (enabled) {
            val ownUnits = maxOf(MIN_UNITS, TOTAL_UNITS / (others.size + 1))
            val shares = if (others.isEmpty()) emptyList() else {
                distribute(TOTAL_UNITS - ownUnits, others.map { it.weightPercent / WEIGHT_STEP })
            }
            others.map { it.area }.zip(shares).toMap() + (area to ownUnits)
        } else {
            others.map { it.area }.zip(distribute(TOTAL_UNITS, others.map { it.weightPercent / WEIGHT_STEP })).toMap()
        }
        return LearningPreferences(
            areas.map { pref ->
                when {
                    pref.area == area -> pref.copy(enabled = enabled, weightPercent = (weights[area] ?: 0) * WEIGHT_STEP)
                    pref.enabled || weights.containsKey(pref.area) ->
                        pref.copy(weightPercent = (weights[pref.area] ?: 0) * WEIGHT_STEP)
                    else -> pref
                }
            }
        )
    }

    fun withObjective(objective: LearningObjective, selected: Boolean): LearningPreferences =
        replace(objective.area) {
            it.copy(objectives = if (selected) it.objectives + objective else it.objectives - objective)
        }

    fun withPreferredMinutes(area: FocusArea, minutes: Int): LearningPreferences =
        replace(area) { it.copy(preferredMinutes = minutes) }

    private fun withWeights(unitsByArea: Map<FocusArea, Int>): LearningPreferences =
        LearningPreferences(areas.map { pref ->
            unitsByArea[pref.area]?.let { pref.copy(weightPercent = it * WEIGHT_STEP) } ?: pref
        })

    private fun replace(area: FocusArea, change: (AreaPreference) -> AreaPreference) =
        LearningPreferences(areas.map { if (it.area == area) change(it) else it })

    companion object {
        const val WEIGHT_STEP = 5
        const val MIN_ENABLED_WEIGHT = 10
        const val MAX_WEIGHT = 100
        const val DEFAULT_MINUTES = 10
        val ALLOWED_MINUTES: List<Int> = listOf(5, 10, 15, 20, 30)

        private const val MIN_UNITS = MIN_ENABLED_WEIGHT / WEIGHT_STEP
        private const val TOTAL_UNITS = MAX_WEIGHT / WEIGHT_STEP

        /** Used until the user saves their own: every area on, split evenly, no objectives chosen. */
        val DEFAULT = LearningPreferences(
            FocusArea.entries.map { AreaPreference(it, enabled = true, weightPercent = MAX_WEIGHT / FocusArea.entries.size) }
        )

        /**
         * Splits [totalUnits] among areas that now hold [currentUnits] each, in proportion to those,
         * every one keeping at least [MIN_UNITS]. The result adds up to [totalUnits] exactly (largest
         * remainder, ties to the earlier area).
         */
        internal fun distribute(totalUnits: Int, currentUnits: List<Int>): List<Int> {
            val count = currentUnits.size
            val extra = totalUnits - MIN_UNITS * count
            val weightSum = currentUnits.sum().takeIf { it > 0 } ?: count
            val raw = currentUnits.map { extra.toDouble() * (if (currentUnits.sum() > 0) it else 1) / weightSum }
            val floors = raw.map { it.toInt() }.toMutableList()
            var left = extra - floors.sum()
            raw.withIndex().sortedWith(compareByDescending<IndexedValue<Double>> { it.value - floors[it.index] }.thenBy { it.index })
                .forEach { if (left > 0) { floors[it.index]++; left-- } }
            return floors.map { it + MIN_UNITS }
        }
    }
}

/** A rule a [LearningPreferences] value breaks. */
sealed interface PreferenceProblem {
    data object AreaSetMismatch : PreferenceProblem
    data object NoAreaEnabled : PreferenceProblem
    data class WeightOutOfRange(val area: FocusArea, val weightPercent: Int) : PreferenceProblem
    data class DisabledAreaHasWeight(val area: FocusArea) : PreferenceProblem
    data class WeightNotInSteps(val area: FocusArea, val weightPercent: Int) : PreferenceProblem
    data class WeightsDoNotAddUp(val enabledSum: Int) : PreferenceProblem
    data class ObjectiveInWrongArea(val objective: LearningObjective, val area: FocusArea) : PreferenceProblem
    data class MinutesNotAllowed(val area: FocusArea, val minutes: Int) : PreferenceProblem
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
