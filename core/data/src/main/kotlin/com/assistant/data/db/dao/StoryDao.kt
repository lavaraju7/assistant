package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.assistant.data.db.entity.StoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StoryDao {

    @Query("SELECT * FROM story ORDER BY updated_at DESC")
    fun observeStories(): Flow<List<StoryEntity>>

    @Query("SELECT * FROM story WHERE id = :id")
    fun observeStory(id: String): Flow<StoryEntity?>

    @Query("SELECT * FROM story WHERE id = :id")
    suspend fun getStory(id: String): StoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStory(story: StoryEntity)

    @Query("DELETE FROM story WHERE id = :id")
    suspend fun deleteStoryRow(id: String)

    @Query("UPDATE exercise_attempt SET story_id = NULL WHERE story_id = :id")
    suspend fun unlinkTellings(id: String)

    /** The story goes; its tellings stay as ordinary recordings (SPEC.md CC6). */
    @Transaction
    suspend fun deleteStory(id: String) {
        unlinkTellings(id)
        deleteStoryRow(id)
    }
}
