package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.SpeechReportEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SpeechReportDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: SpeechReportEntity)

    @Query("SELECT * FROM speech_report WHERE id = :id LIMIT 1")
    suspend fun getReport(id: String): SpeechReportEntity?

    @Query("SELECT * FROM speech_report WHERE recording_id = :recordingId LIMIT 1")
    suspend fun getReportForRecording(recordingId: String): SpeechReportEntity?

    @Query("SELECT * FROM speech_report WHERE id = :id LIMIT 1")
    fun observeReport(id: String): Flow<SpeechReportEntity?>

    @Query("SELECT * FROM speech_report WHERE recording_id = :recordingId LIMIT 1")
    fun observeReportForRecording(recordingId: String): Flow<SpeechReportEntity?>

    @Query("SELECT * FROM speech_report ORDER BY created_at DESC")
    suspend fun getAllReports(): List<SpeechReportEntity>

    @Query("DELETE FROM speech_report WHERE id = :id")
    suspend fun deleteReport(id: String)
}
