package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.AssessmentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AssessmentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssessment(assessment: AssessmentEntity)

    @Query("SELECT * FROM assessment WHERE id = :id")
    suspend fun getAssessmentById(id: String): AssessmentEntity?

    @Query("SELECT * FROM assessment WHERE recording_id = :recordingId ORDER BY created_at DESC")
    suspend fun getAssessmentsByRecordingId(recordingId: String): List<AssessmentEntity>

    @Query("SELECT * FROM assessment WHERE recording_id = :recordingId ORDER BY created_at DESC")
    fun observeAssessmentsByRecordingId(recordingId: String): Flow<List<AssessmentEntity>>

    /** Only communication assessments count: old interview content rows are not shown (SPEC.md CC3). */
    @Query("SELECT DISTINCT recording_id FROM assessment WHERE recording_id IS NOT NULL AND kind = 'communication'")
    fun observeAssessedRecordingIds(): Flow<List<String>>

    @Query("SELECT * FROM assessment WHERE turn_id = :turnId ORDER BY created_at DESC")
    suspend fun getAssessmentsByTurnId(turnId: String): List<AssessmentEntity>

    @Query("SELECT * FROM assessment WHERE turn_id = :turnId ORDER BY created_at DESC")
    fun observeAssessmentsByTurnId(turnId: String): Flow<List<AssessmentEntity>>

    @Query("SELECT * FROM assessment WHERE session_id = :sessionId ORDER BY created_at DESC")
    suspend fun getAssessmentsBySessionId(sessionId: String): List<AssessmentEntity>

    @Query("DELETE FROM assessment WHERE id = :id")
    suspend fun deleteAssessmentById(id: String)

    @Query("DELETE FROM assessment WHERE recording_id = :recordingId")
    suspend fun deleteAssessmentsByRecordingId(recordingId: String)
}
