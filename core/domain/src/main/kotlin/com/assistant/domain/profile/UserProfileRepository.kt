package com.assistant.domain.profile

import kotlinx.coroutines.flow.Flow

interface UserProfileRepository {
    fun getProfileFlow(): Flow<UserProfile?>
    suspend fun getProfile(): UserProfile?
    suspend fun saveProfile(profile: UserProfile)
    suspend fun clearAll()
}
