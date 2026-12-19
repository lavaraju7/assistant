package com.assistant.domain.story

import kotlinx.coroutines.flow.Flow

/**
 * The story bank (SPEC.md CC6). Stories are kept only in the encrypted local database.
 */
interface StoryRepository {
    /** Every story, archived ones included, most recently changed first. */
    fun observeStories(): Flow<List<Story>>

    fun observeStory(id: String): Flow<Story?>

    suspend fun getStory(id: String): Story?

    /** Inserts or replaces by id. */
    suspend fun saveStory(story: Story)

    /**
     * Deletes the story. Its tellings stay as ordinary recordings: their attempts' story link is
     * cleared in the same transaction.
     */
    suspend fun deleteStory(id: String)
}
