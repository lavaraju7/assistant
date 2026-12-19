package com.assistant.data.story

import com.assistant.data.db.dao.StoryDao
import com.assistant.data.db.entity.StoryEntity
import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryRepositoryTest {

    private class FakeStoryDao : StoryDao {
        val rows = MutableStateFlow<Map<String, StoryEntity>>(emptyMap())
        val unlinked = mutableListOf<String>()
        override fun observeStories(): Flow<List<StoryEntity>> = rows.map { it.values.sortedByDescending { r -> r.updatedAt } }
        override fun observeStory(id: String): Flow<StoryEntity?> = rows.map { it[id] }
        override suspend fun getStory(id: String) = rows.value[id]
        override suspend fun upsertStory(story: StoryEntity) { rows.value = rows.value + (story.id to story) }
        override suspend fun deleteStoryRow(id: String) { rows.value = rows.value - id }
        override suspend fun unlinkTellings(id: String) { unlinked += id }
    }

    private val dao = FakeStoryDao()
    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, default = Dispatchers.Unconfined, main = Dispatchers.Main)
    private val repository = StoryRepositoryImpl(dao, dispatchers)

    private val story = Story("s1", "Launch night", StoryType.PROBLEM_SOLVED, "server down, wrong date", createdAt = 1, updatedAt = 2, archived = true)

    @Test
    fun aSavedStoryReadsBackUnchanged() = runTest {
        repository.saveStory(story)
        assertEquals(story, repository.getStory("s1"))
        assertEquals(listOf(story), repository.observeStories().first())
        assertEquals(story, repository.observeStory("s1").first())
    }

    @Test
    fun aRowWithAnUnknownTypeIsSkipped() = runTest {
        dao.upsertStory(StoryEntity("old", "From a later version", "SAGA", "", 1, 1, false))
        repository.saveStory(story)
        assertEquals(listOf("s1"), repository.observeStories().first().map { it.id })
        assertNull(repository.getStory("old"))
    }

    @Test
    fun deletingAStoryUnlinksItsTellingsFirst() = runTest {
        repository.saveStory(story)
        repository.deleteStory("s1")
        assertEquals(listOf("s1"), dao.unlinked)
        assertNull(repository.getStory("s1"))
    }
}
