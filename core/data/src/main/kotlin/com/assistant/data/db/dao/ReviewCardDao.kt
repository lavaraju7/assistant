package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.assistant.data.db.entity.ReviewCardEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReviewCardDao {

    @Upsert
    suspend fun upsertReviewCard(card: ReviewCardEntity)

    @Query("SELECT * FROM review_card ORDER BY next_review_due ASC")
    fun getReviewCardsFlow(): Flow<List<ReviewCardEntity>>

    @Query("SELECT * FROM review_card WHERE next_review_due <= :nowMs ORDER BY next_review_due ASC")
    suspend fun getDueReviewCards(nowMs: Long): List<ReviewCardEntity>

    @Query("SELECT * FROM review_card WHERE id = :id")
    suspend fun getReviewCard(id: String): ReviewCardEntity?

    @Query("DELETE FROM review_card WHERE id = :id")
    suspend fun deleteReviewCard(id: String)

    @Query("DELETE FROM review_card")
    suspend fun clearAllReviewCards()
}
