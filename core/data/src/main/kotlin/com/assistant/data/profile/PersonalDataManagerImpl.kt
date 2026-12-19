package com.assistant.data.profile

import com.assistant.domain.common.AppDispatchers
import kotlinx.coroutines.CancellationException
import com.assistant.domain.speech.live.LiveCoachLevel
import android.content.Context
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.assistant.data.db.AppDatabase
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.profile.EncryptedAudioHelper
import com.assistant.domain.profile.ExportSummary
import com.assistant.domain.profile.PersonalDataManager
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.SpeechSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PersonalDataManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val encryptedAudioHelper: EncryptedAudioHelper,
    private val speechSettingsRepository: SpeechSettingsRepository,
    private val coachingPackRepository: CoachingPackRepository,
    private val dispatchers: AppDispatchers
) : PersonalDataManager {

    override suspend fun exportAllToZip(outputStream: OutputStream): DomainResult<ExportSummary> =
        withContext(dispatchers.io) {
            try {
                val db = database.openHelper.readableDatabase

                val profileArr = exportTable(db, "user_profile")
                val sessionsArr = exportTable(db, "session")
                val turnsArr = exportTable(db, "turn")
                val assessmentsArr = exportTable(db, "assessment")
                val recordingsArr = exportTable(db, "recording")
                val speechReportsArr = exportTable(db, "speech_report")
                val transcriptWordsArr = exportTable(db, "transcript_word")
                val speechObsArr = exportTable(db, "speech_observation")
                val documentsArr = exportTable(db, "document")
                val skillsArr = exportTable(db, "skill")
                val skillObsArr = exportTable(db, "skill_observation")
                val memoryItemsArr = exportTable(db, "memory_item")
                val memoryEvidenceArr = exportTable(db, "memory_evidence")
                val reviewCardsArr = exportTable(db, "review_card")
                val exerciseAttemptsArr = exportTable(db, "exercise_attempt")
                val trackPreferencesArr = exportTable(db, "learning_track_preference")
                val storiesArr = exportTable(db, "story")
                val dismissedSkillsArr = exportTable(db, "dismissed_skill")
                val choicesArr = exportTable(db, "recommendation_choice")

                val summary = ExportSummary(
                    sessionCount = sessionsArr.length(),
                    turnCount = turnsArr.length(),
                    assessmentCount = assessmentsArr.length(),
                    recordingCount = recordingsArr.length(),
                    documentCount = documentsArr.length(),
                    skillCount = skillsArr.length(),
                    memoryItemCount = memoryItemsArr.length()
                )

                val recordings = database.recordingDao().getAllRecordings()

                ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
                    val manifest = JSONObject().apply {
                        put("formatVersion", 1)
                        put("exportedAtMs", System.currentTimeMillis())
                        put("schemaVersion", AppDatabase.SCHEMA_VERSION)
                        put("sessions", summary.sessionCount)
                        put("turns", summary.turnCount)
                        put("assessments", summary.assessmentCount)
                        put("recordings", summary.recordingCount)
                        put("documents", summary.documentCount)
                        put("skills", summary.skillCount)
                        put("memoryItems", summary.memoryItemCount)
                    }
                    writeJsonEntry(zip, "manifest.json", manifest.toString(2))

                    writeJsonEntry(
                        zip,
                        "profile.json",
                        JSONObject().apply { put("user_profile", profileArr) }.toString(2)
                    )
                    writeJsonEntry(
                        zip,
                        "sessions.json",
                        JSONObject().apply {
                            put("sessions", sessionsArr)
                            put("turns", turnsArr)
                        }.toString(2)
                    )
                    writeJsonEntry(
                        zip,
                        "assessments.json",
                        JSONObject().apply { put("assessments", assessmentsArr) }.toString(2)
                    )
                    writeJsonEntry(
                        zip,
                        "speech.json",
                        JSONObject().apply {
                            put("recordings", recordingsArr)
                            put("speech_reports", speechReportsArr)
                            put("transcript_words", transcriptWordsArr)
                            put("speech_observations", speechObsArr)
                        }.toString(2)
                    )
                    writeJsonEntry(
                        zip,
                        "learning.json",
                        JSONObject().apply {
                            put("skills", skillsArr)
                            put("skill_observations", skillObsArr)
                            put("memory_items", memoryItemsArr)
                            put("memory_evidence", memoryEvidenceArr)
                            put("review_cards", reviewCardsArr)
                            put("exercise_attempts", exerciseAttemptsArr)
                            put("learning_track_preferences", trackPreferencesArr)
                            put("stories", storiesArr)
                            put("dismissed_skills", dismissedSkillsArr)
                            put("recommendation_choices", choicesArr)
                        }.toString(2)
                    )
                    writeJsonEntry(
                        zip,
                        "knowledge.json",
                        JSONObject().apply { put("documents", documentsArr) }.toString(2)
                    )

                    // Each recording is decrypted to a temporary file first, so a missing or corrupt
                    // one is left out and listed instead of becoming an empty entry (F23).
                    val unreadableRecordings = JSONArray()
                    val scratch = File.createTempFile("export_audio", ".wav", context.cacheDir)
                    try {
                        for (rec in recordings) {
                            val decrypted = scratch.outputStream().use { out ->
                                encryptedAudioHelper.decryptRecordingToWavStream(
                                    encryptedPath = rec.path,
                                    sampleRate = rec.sampleRate,
                                    outputStream = out
                                )
                            }
                            if (!decrypted) {
                                unreadableRecordings.put(rec.id)
                                continue
                            }
                            zip.putNextEntry(ZipEntry("audio/${rec.id}.wav"))
                            scratch.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    } finally {
                        scratch.delete()
                    }
                    if (unreadableRecordings.length() > 0) {
                        writeJsonEntry(
                            zip,
                            "audio/unreadable_recordings.json",
                            JSONObject().apply { put("recordingIds", unreadableRecordings) }.toString(2)
                        )
                    }
                }

                DomainResult.Success(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DomainResult.Failure("Failed to export personal data: ${e.message}", e)
            }
        }

    override suspend fun deleteEverything(): DomainResult<Unit> = withContext(dispatchers.io) {
        try {
            database.runInTransaction {
                val db = database.openHelper.writableDatabase
                val personalTables = listOf(
                    "user_profile",
                    "turn",
                    "session",
                    "transcript_word",
                    "speech_report",
                    "speech_observation",
                    "recording",
                    "assessment",
                    "chunk",
                    "document",
                    "skill_observation",
                    "skill",
                    "memory_evidence",
                    "memory_item",
                    "review_card",
                    "exercise_attempt",
                    "learning_track_preference",
                    "story",
                    "dismissed_skill",
                    "recommendation_choice"
                )
                for (table in personalTables) {
                    db.execSQL("DELETE FROM `$table`")
                }
                db.execSQL("INSERT INTO chunk_fts(chunk_fts) VALUES('rebuild')")
            }

            encryptedAudioHelper.wipeAudioKeysAndFiles()
            File(context.filesDir, "documents").deleteRecursively()
            File(context.filesDir, "packs").deleteRecursively()
            File(context.filesDir, "datastore/interview_settings.preferences_pb").delete() // left by versions with interviews
            coachingPackRepository.reload() // deleted packs must stop being listed (F22)

            speechSettingsRepository.resetFillerLexicon()
            speechSettingsRepository.setAudioRetentionPolicy(AudioRetentionPolicy.KEEP_FOREVER)
            speechSettingsRepository.setLiveCoachLevel(LiveCoachLevel.GENTLE)
            speechSettingsRepository.setLiveCoachVibration(false)

            DomainResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure("Failed to delete personal data: ${e.message}", e)
        }
    }

    private fun writeJsonEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun exportTable(db: SupportSQLiteDatabase, tableName: String): JSONArray {
        val array = JSONArray()
        db.query("SELECT * FROM `$tableName`").use { cursor ->
            while (cursor.moveToNext()) {
                val row = JSONObject()
                for (i in 0 until cursor.columnCount) {
                    val colName = cursor.getColumnName(i)
                    when (cursor.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> row.put(colName, JSONObject.NULL)
                        Cursor.FIELD_TYPE_INTEGER -> row.put(colName, cursor.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> row.put(colName, cursor.getDouble(i))
                        Cursor.FIELD_TYPE_STRING -> row.put(colName, cursor.getString(i))
                        Cursor.FIELD_TYPE_BLOB -> {
                            val bytes = cursor.getBlob(i)
                            row.put(colName, "${bytes.size} bytes")
                        }
                    }
                }
                array.put(row)
            }
        }
        return array
    }
}
