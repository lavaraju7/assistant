package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.assistant.data.db.entity.RecommendationChoiceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RecommendationChoiceDao {
    @Query("SELECT * FROM recommendation_choice ORDER BY at ASC")
    fun observeAll(): Flow<List<RecommendationChoiceEntity>>

    @Upsert
    suspend fun upsert(row: RecommendationChoiceEntity)

    @Query("DELETE FROM recommendation_choice WHERE id = :id")
    suspend fun remove(id: String)

    @Query("DELETE FROM recommendation_choice")
    suspend fun clearAll()
}
