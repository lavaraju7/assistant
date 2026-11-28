package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.assistant.data.db.entity.RecordingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(recording: RecordingEntity)

    @Update
    suspend fun updateRecording(recording: RecordingEntity)

    @Query("SELECT * FROM recording WHERE id = :id LIMIT 1")
    suspend fun getRecording(id: String): RecordingEntity?

    @Query("SELECT * FROM recording ORDER BY created_at DESC")
    fun observeAllRecordings(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recording ORDER BY created_at DESC")
    suspend fun getAllRecordings(): List<RecordingEntity>

    @Query("DELETE FROM recording WHERE id = :id")
    suspend fun deleteRecording(id: String)

    @Query("DELETE FROM recording WHERE id IN (:ids)")
    suspend fun deleteRecordings(ids: List<String>)

    @Query("DELETE FROM recording")
    suspend fun deleteAllRecordings()

    @Query("SELECT * FROM recording WHERE retention_deadline IS NOT NULL AND retention_deadline <= :currentTimeMs")
    suspend fun getExpiredRecordings(currentTimeMs: Long): List<RecordingEntity>
}
