package com.assistant.data.profile

import com.assistant.data.db.dao.UserProfileDao
import com.assistant.data.db.entity.UserProfileEntity
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** Serialises every write, so [updateProfile]'s read-modify-write is atomic. */
    private val writeLock = Mutex()

    override suspend fun saveProfile(profile: UserProfile) {
        writeLock.withLock { userProfileDao.upsertProfile(UserProfileEntity.fromDomain(profile)) }
    }

    override suspend fun updateProfile(transform: (UserProfile) -> UserProfile): UserProfile =
        writeLock.withLock {
            val updated = transform(userProfileDao.getProfile()?.toDomain() ?: UserProfile(name = "", goals = ""))
            userProfileDao.upsertProfile(UserProfileEntity.fromDomain(updated))
            updated
        }

    override suspend fun clearAll() {
        userProfileDao.deleteAll()
    }
}
