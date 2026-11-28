package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.assistant.data.db.entity.SessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM session ORDER BY started_at DESC")
    fun getAllSessionsFlow(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM session WHERE id = :id LIMIT 1")
    fun getSessionFlow(id: String): Flow<SessionEntity?>

    @Query("SELECT * FROM session WHERE id = :id LIMIT 1")
    suspend fun getSession(id: String): SessionEntity?

    @Query("SELECT * FROM session WHERE status = 'ACTIVE' ORDER BY started_at DESC")
    suspend fun getActiveSessions(): List<SessionEntity>

    @Upsert
    suspend fun upsertSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSession(session: SessionEntity)

    @Update
    suspend fun updateSession(session: SessionEntity)

    @Query("UPDATE session SET summary = :summary WHERE id = :id")
    suspend fun updateSummary(id: String, summary: String?): Int

    @Query("DELETE FROM session WHERE id = :id")
    suspend fun deleteSession(id: String): Int

    @Query("DELETE FROM session")
    suspend fun deleteAll(): Int
}
