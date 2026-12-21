package com.assistant.data.speech

import kotlinx.coroutines.CancellationException
import android.content.Context
import com.assistant.data.db.dao.RecordingDao
import com.assistant.data.db.dao.SpeechObservationDao
import com.assistant.data.db.dao.SpeechReportDao
import com.assistant.data.db.dao.TranscriptWordDao
import com.assistant.data.db.entity.RecordingEntity
import com.assistant.data.db.entity.SpeechObservationEntity
import com.assistant.data.db.entity.SpeechReportEntity
import com.assistant.data.db.entity.TranscriptWordEntity
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.SpeechReport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecordingRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recordingDao: RecordingDao,
    private val transcriptWordDao: TranscriptWordDao,
    private val speechReportDao: SpeechReportDao,
    private val speechObservationDao: SpeechObservationDao
) : RecordingRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun saveRecording(
        recording: RecordingItem,
        words: List<AsrWord>,
        report: SpeechReport,
        asrModelId: String,
        sessionId: String?
    ): String {
        val reportId = UUID.randomUUID().toString()

        val recordingEntity = RecordingEntity(
            id = recording.id,
            path = recording.filePath,
            durationMs = recording.durationMs,
            sampleRate = recording.sampleRate,
            fileSizeBytes = recording.fileSizeBytes,
            createdAt = recording.createdAt,
            retentionDeadline = recording.retentionDeadline
        )
        recordingDao.insertRecording(recordingEntity)

        val wordEntities = words.mapIndexed { index, word ->
            TranscriptWordEntity(
                recordingId = recording.id,
                wordIndex = index,
                text = word.word,
                startMs = word.startMs,
                endMs = word.endMs,
                confidence = word.confidence
            )
        }
        transcriptWordDao.insertWords(wordEntities)

        val reportEntity = SpeechReportEntity(
            id = reportId,
            recordingId = recording.id,
            sessionId = sessionId,
            metricsJson = json.encodeToString(report),
            metricsVersion = report.metricsVersion,
            asrModelId = asrModelId,
            createdAt = System.currentTimeMillis()
        )
        speechReportDao.insertReport(reportEntity)

        val observationEntities = report.observations.map { obs ->
            SpeechObservationEntity(
                reportId = reportId,
                startMs = obs.startMs,
                endMs = obs.endMs,
                kind = obs.kind.name,
                metricKey = obs.metricKey,
                text = obs.text
            )
        }
        speechObservationDao.insertObservations(observationEntities)

        return reportId
    }

    override suspend fun getRecording(id: String): RecordingItem? {
        val entity = recordingDao.getRecording(id) ?: return null
        return entity.toDomain()
    }

    override fun observeAllRecordings(): Flow<List<RecordingItem>> {
        return recordingDao.observeAllRecordings().map { list ->
            list.map { it.toDomain() }
        }
    }

    override suspend fun getAllRecordings(): List<RecordingItem> {
        return recordingDao.getAllRecordings().map { it.toDomain() }
    }

    override suspend fun getTranscriptWords(recordingId: String): List<AsrWord> {
        return transcriptWordDao.getWordsForRecording(recordingId).map { entity ->
            AsrWord(
                word = entity.text,
                startMs = entity.startMs,
                endMs = entity.endMs,
                confidence = entity.confidence
            )
        }
    }

    override suspend fun getSpeechReport(recordingId: String): SpeechReport? {
        val reportEntity = speechReportDao.getReportForRecording(recordingId) ?: return null
        return try {
            json.decodeFromString<SpeechReport>(reportEntity.metricsJson)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun getDatedSpeechReports(): List<com.assistant.domain.speech.DatedSpeechReport> =
        speechReportDao.getAllReports().asReversed().mapNotNull { entity ->
            try {
                com.assistant.domain.speech.DatedSpeechReport(entity.createdAt, json.decodeFromString<SpeechReport>(entity.metricsJson))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

    override suspend fun getAllSpeechReports(): List<SpeechReport> {
        val entities = speechReportDao.getAllReports()
        return entities.mapNotNull { entity ->
            try {
                json.decodeFromString<SpeechReport>(entity.metricsJson)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> {
        return speechReportDao.observeReportForRecording(recordingId).map { reportEntity ->
            if (reportEntity == null) null
            else {
                try {
                    json.decodeFromString<SpeechReport>(reportEntity.metricsJson)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    override suspend fun deleteRecording(id: String) {
        val entity = recordingDao.getRecording(id)
        if (entity != null) {
            deleteAudioFile(entity.path)
            recordingDao.deleteRecording(id)
        }
    }

    override suspend fun deleteAllRecordings() {
        val recordings = recordingDao.getAllRecordings()
        recordings.forEach { entity ->
            deleteAudioFile(entity.path)
        }
        recordingDao.deleteAllRecordings()
    }

    override suspend fun enforceRetentionPolicy(currentTimeMs: Long): Int {
        val expired = recordingDao.getExpiredRecordings(currentTimeMs)
        expired.forEach { entity ->
            deleteAudioFile(entity.path)
            recordingDao.deleteRecording(entity.id)
        }
        return expired.size
    }

    private fun deleteAudioFile(path: String) {
        if (path.isNotBlank()) {
            try {
                val file = File(path)
                if (file.exists()) {
                    file.delete()
                }
            } catch (_: SecurityException) {
                // The row is removed regardless; an undeletable file is left for the next wipe.
            }
        }
    }

    private fun RecordingEntity.toDomain(): RecordingItem {
        return RecordingItem(
            id = id,
            filePath = path,
            durationMs = durationMs,
            sampleRate = sampleRate,
            fileSizeBytes = fileSizeBytes,
            createdAt = createdAt,
            retentionDeadline = retentionDeadline
        )
    }
}
