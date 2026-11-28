package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.assistant.data.db.entity.MemoryEvidenceEntity
import com.assistant.data.db.entity.MemoryItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    @Upsert
    suspend fun upsertMemoryItem(item: MemoryItemEntity)

    @Query("SELECT * FROM memory_item ORDER BY updated_at DESC")
    fun getMemoryItemsFlow(): Flow<List<MemoryItemEntity>>

    @Query("SELECT * FROM memory_item WHERE status = 'CONFIRMED' ORDER BY updated_at DESC")
    suspend fun getConfirmedMemoryItems(): List<MemoryItemEntity>

    @Query("SELECT * FROM memory_item WHERE id = :id")
    suspend fun getMemoryItem(id: String): MemoryItemEntity?

    @Query("UPDATE memory_item SET status = :status, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAt: Long)

    @Query("DELETE FROM memory_item WHERE id = :id")
    suspend fun deleteMemoryItem(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvidence(evidence: List<MemoryEvidenceEntity>)

    @Query("SELECT * FROM memory_evidence WHERE memory_item_id = :memoryItemId ORDER BY timestamp DESC")
    suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidenceEntity>

    @Query("UPDATE memory_evidence SET quality = :quality WHERE assessment_id = :assessmentId")
    suspend fun updateEvidenceQualityByAssessment(assessmentId: String, quality: String)

    @Query("DELETE FROM memory_item")
    suspend fun clearAllMemoryItems()

    @Query("DELETE FROM memory_evidence")
    suspend fun clearAllEvidence()
}
