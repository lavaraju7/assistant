package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.AreaPreference

/**
 * One row per focus area (M10 Task 2, decisions 25 and 88). The column is still called `track`; it holds a
 * [FocusArea] name, or `COMMUNICATION`/`INTERVIEW` in rows written before 2026-12-19.
 * [objectives] holds `LearningObjective` names separated by commas; empty when none are chosen.
 */
@Entity(tableName = "learning_track_preference")
data class LearningTrackPreferenceEntity(
    @PrimaryKey @ColumnInfo(name = "track") val track: String,
    @ColumnInfo(name = "enabled") val enabled: Boolean,
    @ColumnInfo(name = "weight_percent") val weightPercent: Int,
    @ColumnInfo(name = "objectives") val objectives: String,
    @ColumnInfo(name = "preferred_minutes") val preferredMinutes: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
) {
    /** Null when the stored track name is unknown. Unknown objective names are dropped. */
    fun toDomain(): AreaPreference? {
        val domainArea = FocusArea.entries.firstOrNull { it.name == track } ?: return null
        val domainObjectives = objectives.split(SEPARATOR)
            .mapNotNull { name -> LearningObjective.entries.firstOrNull { it.name == name } }
            .toSet()
        return AreaPreference(
            area = domainArea,
            enabled = enabled,
            weightPercent = weightPercent,
            objectives = domainObjectives,
            preferredMinutes = preferredMinutes
        )
    }

    companion object {
        private const val SEPARATOR = ","

        fun fromDomain(preference: AreaPreference, updatedAt: Long) = LearningTrackPreferenceEntity(
            track = preference.area.name,
            enabled = preference.enabled,
            weightPercent = preference.weightPercent,
            objectives = preference.objectives.map { it.name }.sorted().joinToString(SEPARATOR),
            preferredMinutes = preference.preferredMinutes,
            updatedAt = updatedAt
        )

        /**
         * Null when nothing readable is stored. Four rows, one per [FocusArea], are the current form.
         * Rows saved before 2026-12-19 (`COMMUNICATION` and `INTERVIEW`) are mapped, not dropped
         * (SPEC.md CC1): every area on at an equal share, the old preferred length kept, and the
         * old objectives that still exist kept (behavioural stories become storytelling). They are
         * written back in the new form the next time the user saves.
         */
        fun toPreferences(rows: List<LearningTrackPreferenceEntity>): LearningPreferences? {
            val byArea = rows.mapNotNull { it.toDomain() }.associateBy { it.area }
            if (FocusArea.entries.all { it in byArea }) {
                return LearningPreferences(FocusArea.entries.map { byArea.getValue(it) })
            }
            val legacy = rows.filter { it.track in LEGACY_TRACKS }
            if (legacy.isEmpty()) return null
            val minutes = (legacy.firstOrNull { it.enabled } ?: legacy.first()).preferredMinutes
                .takeIf { it in LearningPreferences.ALLOWED_MINUTES } ?: LearningPreferences.DEFAULT_MINUTES
            val objectives = legacy.flatMap { it.objectives.split(SEPARATOR) }
                .mapNotNull { name -> LEGACY_OBJECTIVES[name] ?: LearningObjective.entries.firstOrNull { it.name == name } }
                .toSet()
            return LearningPreferences(
                FocusArea.entries.map { area ->
                    AreaPreference(
                        area = area,
                        enabled = true,
                        weightPercent = LearningPreferences.MAX_WEIGHT / FocusArea.entries.size,
                        objectives = objectives.filter { it.area == area }.toSet(),
                        preferredMinutes = minutes
                    )
                }
            )
        }

        private val LEGACY_TRACKS = setOf("COMMUNICATION", "INTERVIEW")
        private val LEGACY_OBJECTIVES = mapOf("BEHAVIOURAL_STORIES" to LearningObjective.TELL_STORIES)
    }
}
