package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.assistant.data.db.entity.TurnEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TurnDao {
    @Query("SELECT * FROM turn WHERE session_id = :sessionId ORDER BY turn_index ASC")
    fun getTurnsForSessionFlow(sessionId: String): Flow<List<TurnEntity>>

    @Query("SELECT * FROM turn WHERE session_id = :sessionId ORDER BY turn_index ASC")
    suspend fun getTurnsForSession(sessionId: String): List<TurnEntity>

    @Query("SELECT COUNT(*) FROM turn WHERE session_id = :sessionId")
    suspend fun countTurnsForSession(sessionId: String): Int

    @Query("SELECT * FROM turn WHERE id = :id LIMIT 1")
    suspend fun getTurn(id: String): TurnEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTurn(turn: TurnEntity)

    @Update
    suspend fun updateTurn(turn: TurnEntity)

    @Query("DELETE FROM turn WHERE session_id = :sessionId")
    suspend fun deleteTurnsForSession(sessionId: String): Int

    @Query("DELETE FROM turn WHERE id = :id")
    suspend fun deleteTurn(id: String): Int
}
