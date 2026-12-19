package com.assistant.data.story

import com.assistant.data.db.dao.StoryDao
import com.assistant.data.db.entity.StoryEntity
import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The story bank in the encrypted database (P3.2). Rows with an unknown story type are skipped. */
@Singleton
class StoryRepositoryImpl @Inject constructor(
    private val dao: StoryDao,
    private val dispatchers: AppDispatchers
) : StoryRepository {

    override fun observeStories(): Flow<List<Story>> =
        dao.observeStories().map { rows -> rows.mapNotNull { it.toDomain() } }.flowOn(dispatchers.io)

    override fun observeStory(id: String): Flow<Story?> =
        dao.observeStory(id).map { it?.toDomain() }.flowOn(dispatchers.io)

    override suspend fun getStory(id: String): Story? = withContext(dispatchers.io) { dao.getStory(id)?.toDomain() }

    override suspend fun saveStory(story: Story) = withContext(dispatchers.io) {
        dao.upsertStory(StoryEntity.fromDomain(story))
    }

    override suspend fun deleteStory(id: String) = withContext(dispatchers.io) { dao.deleteStory(id) }
}
