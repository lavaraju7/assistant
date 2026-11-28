package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.SpeechObservationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SpeechObservationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservations(observations: List<SpeechObservationEntity>)

    @Query("SELECT * FROM speech_observation WHERE report_id = :reportId ORDER BY start_ms ASC")
    suspend fun getObservationsForReport(reportId: String): List<SpeechObservationEntity>

    @Query("SELECT * FROM speech_observation WHERE report_id = :reportId ORDER BY start_ms ASC")
    fun observeObservationsForReport(reportId: String): Flow<List<SpeechObservationEntity>>
}
