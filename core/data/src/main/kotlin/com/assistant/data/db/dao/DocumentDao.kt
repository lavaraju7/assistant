package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.DocumentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity)

    @Query("SELECT * FROM document WHERE id = :id LIMIT 1")
    suspend fun getDocument(id: String): DocumentEntity?

    @Query("SELECT * FROM document ORDER BY created_at DESC")
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query("UPDATE document SET status = :status, failure_reason = :failureReason WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, failureReason: String?)

    @Query("UPDATE document SET metadata_json = :metadataJson, quality_json = :qualityJson WHERE id = :id")
    suspend fun updateAnalysis(id: String, metadataJson: String, qualityJson: String)

    @Query("DELETE FROM document WHERE id = :id")
    suspend fun deleteDocument(id: String)
}
