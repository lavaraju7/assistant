package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.assistant.domain.profile.UserProfile

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "goals") val goals: String,
    @ColumnInfo(name = "preferences_json") val preferencesJson: String = "{}",
    @ColumnInfo(name = "is_onboarded") val isOnboarded: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): UserProfile = UserProfile(
        id = id,
        name = name,
        goals = goals,
        preferencesJson = preferencesJson,
        isOnboarded = isOnboarded,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(profile: UserProfile): UserProfileEntity = UserProfileEntity(
            id = profile.id,
            name = profile.name,
            goals = profile.goals,
            preferencesJson = profile.preferencesJson,
            isOnboarded = profile.isOnboarded,
            createdAt = profile.createdAt,
            updatedAt = profile.updatedAt
        )
    }
}
