package com.assistant.domain.profile

import kotlinx.coroutines.flow.Flow

interface UserProfileRepository {
    fun getProfileFlow(): Flow<UserProfile?>
    suspend fun getProfile(): UserProfile?
    suspend fun saveProfile(profile: UserProfile)
    suspend fun clearAll()

    /**
     * Reads the profile (a blank one when none exists), applies [transform] and saves the result
     * as one step, so two screens changing different preferences cannot overwrite each other
     * (PRAGMA_FINDINGS F19). The default is not atomic; the real repository overrides it.
     */
    suspend fun updateProfile(transform: (UserProfile) -> UserProfile): UserProfile {
        val updated = transform(getProfile() ?: UserProfile(name = "", goals = ""))
        saveProfile(updated)
        return updated
    }
}
