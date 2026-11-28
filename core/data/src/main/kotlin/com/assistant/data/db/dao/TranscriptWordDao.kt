package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.TranscriptWordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptWordDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWords(words: List<TranscriptWordEntity>)

    @Query("SELECT * FROM transcript_word WHERE recording_id = :recordingId ORDER BY word_index ASC")
    suspend fun getWordsForRecording(recordingId: String): List<TranscriptWordEntity>

    @Query("SELECT * FROM transcript_word WHERE recording_id = :recordingId ORDER BY word_index ASC")
    fun observeWordsForRecording(recordingId: String): Flow<List<TranscriptWordEntity>>

    @Query("DELETE FROM transcript_word WHERE recording_id = :recordingId")
    suspend fun deleteWordsForRecording(recordingId: String)
}
