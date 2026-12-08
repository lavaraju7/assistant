package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.assistant.data.db.entity.LearningTrackPreferenceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LearningPreferenceDao {
    @Query("SELECT * FROM learning_track_preference")
    fun observeAll(): Flow<List<LearningTrackPreferenceEntity>>

    @Query("SELECT * FROM learning_track_preference")
    suspend fun getAll(): List<LearningTrackPreferenceEntity>

    /** Writes all rows in one transaction. */
    @Upsert
    suspend fun upsertAll(rows: List<LearningTrackPreferenceEntity>)
}
