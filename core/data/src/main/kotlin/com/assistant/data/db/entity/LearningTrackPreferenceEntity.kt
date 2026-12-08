package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningTrack
import com.assistant.domain.learning.TrackPreference

/**
 * One row per learning track (M10 Task 2, ARCHITECTURE.md decision 25).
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
    fun toDomain(): TrackPreference? {
        val domainTrack = LearningTrack.entries.firstOrNull { it.name == track } ?: return null
        val domainObjectives = objectives.split(SEPARATOR)
            .mapNotNull { name -> LearningObjective.entries.firstOrNull { it.name == name } }
            .toSet()
        return TrackPreference(
            track = domainTrack,
            enabled = enabled,
            weightPercent = weightPercent,
            objectives = domainObjectives,
            preferredMinutes = preferredMinutes
        )
    }

    companion object {
        private const val SEPARATOR = ","

        fun fromDomain(preference: TrackPreference, updatedAt: Long) = LearningTrackPreferenceEntity(
            track = preference.track.name,
            enabled = preference.enabled,
            weightPercent = preference.weightPercent,
            objectives = preference.objectives.map { it.name }.sorted().joinToString(SEPARATOR),
            preferredMinutes = preference.preferredMinutes,
            updatedAt = updatedAt
        )

        /** Null unless there is exactly one readable row for each track. */
        fun toPreferences(rows: List<LearningTrackPreferenceEntity>): LearningPreferences? {
            val byTrack = rows.mapNotNull { it.toDomain() }.associateBy { it.track }
            val communication = byTrack[LearningTrack.COMMUNICATION] ?: return null
            val interview = byTrack[LearningTrack.INTERVIEW] ?: return null
            return LearningPreferences(communication = communication, interview = interview)
        }
    }
}
