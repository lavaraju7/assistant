package com.assistant.data.profile

import com.assistant.data.db.dao.UserProfileDao
import com.assistant.data.db.entity.UserProfileEntity
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserProfileRepositoryImpl @Inject constructor(
    private val userProfileDao: UserProfileDao
) : UserProfileRepository {

    override fun getProfileFlow(): Flow<UserProfile?> =
        userProfileDao.getProfileFlow().map { it?.toDomain() }

    override suspend fun getProfile(): UserProfile? =
        userProfileDao.getProfile()?.toDomain()

    override suspend fun saveProfile(profile: UserProfile) {
        userProfileDao.upsertProfile(UserProfileEntity.fromDomain(profile))
    }

    override suspend fun clearAll() {
        userProfileDao.deleteAll()
    }
}
