package com.assistant.data.learning

import com.assistant.data.db.dao.LearningPreferenceDao
import com.assistant.data.db.entity.LearningTrackPreferenceEntity
import com.assistant.domain.common.DomainResult
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LearningPreferencesRepositoryImpl @Inject constructor(
    private val dao: LearningPreferenceDao
) : LearningPreferencesRepository {

    override fun observe(): Flow<LearningPreferences?> =
        dao.observeAll().map { LearningTrackPreferenceEntity.toPreferences(it) }.distinctUntilChanged()

    override suspend fun get(): LearningPreferences? =
        LearningTrackPreferenceEntity.toPreferences(dao.getAll())

    override suspend fun save(preferences: LearningPreferences): DomainResult<Unit> {
        val problems = preferences.problems()
        if (problems.isNotEmpty()) {
            return DomainResult.Failure("Learning priorities not saved: $problems")
        }
        val now = System.currentTimeMillis()
        dao.upsertAll(preferences.tracks.map { LearningTrackPreferenceEntity.fromDomain(it, now) })
        return DomainResult.Success(Unit)
    }
}
