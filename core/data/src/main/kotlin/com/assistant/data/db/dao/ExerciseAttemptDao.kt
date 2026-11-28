package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.ExerciseAttemptEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseAttemptDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttempt(attempt: ExerciseAttemptEntity)

    @Query("SELECT * FROM exercise_attempt ORDER BY completed_at DESC")
    fun getAttemptsFlow(): Flow<List<ExerciseAttemptEntity>>

    @Query("SELECT * FROM exercise_attempt ORDER BY completed_at DESC")
    suspend fun getAllAttempts(): List<ExerciseAttemptEntity>

    @Query("SELECT * FROM exercise_attempt WHERE exercise_id = :exerciseId ORDER BY completed_at DESC")
    suspend fun getAttemptsForExercise(exerciseId: String): List<ExerciseAttemptEntity>

    @Query("DELETE FROM exercise_attempt")
    suspend fun clearAllAttempts()
}
