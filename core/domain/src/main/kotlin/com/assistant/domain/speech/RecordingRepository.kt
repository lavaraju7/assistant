package com.assistant.domain.speech

import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.flow.Flow

/**
 * Metadata and storage information for an encrypted speech recording (F5.9).
 */
data class RecordingItem(
    val id: String,
    val filePath: String,
    val durationMs: Long,
    val sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
    val fileSizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val retentionDeadline: Long? = null
)

/**
 * Repository interface for recordings, transcripts, and speech reports.
 * Persisted in SQLCipher-backed Room database (M4 Task 9).
 */
interface RecordingRepository {
    /**
     * Persist a completed recording session, including word-level transcript and speech report.
     */
    suspend fun saveRecording(
        recording: RecordingItem,
        words: List<AsrWord>,
        report: SpeechReport,
        asrModelId: String,
        sessionId: String? = null
    ): String

    /**
     * Retrieve recording item metadata by id.
     */
    suspend fun getRecording(id: String): RecordingItem?

    /**
     * Observable stream of all recordings, newest first.
     */
    fun observeAllRecordings(): Flow<List<RecordingItem>>

    /**
     * Get snapshot of all recordings.
     */
    suspend fun getAllRecordings(): List<RecordingItem>

    /**
     * Get timestamped ASR words for a recording.
     */
    suspend fun getTranscriptWords(recordingId: String): List<AsrWord>

    /**
     * Retrieve speech report for a recording.
     */
    suspend fun getSpeechReport(recordingId: String): SpeechReport?

    /**
     * Retrieve all available speech reports.
     */
    suspend fun getAllSpeechReports(): List<SpeechReport> = emptyList()

    /** Every speech report with the time it was made, oldest first, for trends over a period. */
    suspend fun getDatedSpeechReports(): List<DatedSpeechReport> = emptyList()

    /**
     * Observe speech report for a recording.
     */
    fun observeSpeechReport(recordingId: String): Flow<SpeechReport?>

    /**
     * Delete an individual recording, its audio file on disk, and cascading database entries (F5.10).
     */
    suspend fun deleteRecording(id: String)

    /**
     * Delete all recordings, audio files on disk, and database entries.
     */
    suspend fun deleteAllRecordings()

    /**
     * Enforces the retention policy at startup: deletes recordings whose retention deadline has passed (N4).
     * Returns count of deleted recordings.
     */
    suspend fun enforceRetentionPolicy(currentTimeMs: Long = System.currentTimeMillis()): Int
}

/** A speech report and when it was made (epoch ms). */
data class DatedSpeechReport(val createdAt: Long, val report: SpeechReport)
