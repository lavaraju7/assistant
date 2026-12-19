package com.assistant.data.db

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.data.db.entity.AssessmentEntity
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.db.entity.RecordingEntity
import com.assistant.data.db.entity.SessionEntity
import com.assistant.data.db.entity.SpeechObservationEntity
import com.assistant.data.db.entity.SpeechReportEntity
import com.assistant.data.db.entity.TranscriptWordEntity
import com.assistant.data.db.entity.TurnEntity
import com.assistant.data.db.entity.UserProfileEntity
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.evaluation.EvaluationRepositoryImpl
import com.assistant.data.learning.LearningRepositoryImpl
import com.assistant.data.speech.RecordingRepositoryImpl
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    private lateinit var context: Context
    private lateinit var keyManager: DatabaseKeyManager
    private lateinit var database: AppDatabase
    private val dbName = "test_encrypted_assistant.db"

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)

        keyManager = DatabaseKeyManager(context)
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)

        database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        if (::database.isInitialized && database.isOpen) {
            database.close()
        }
        context.deleteDatabase(dbName)
    }

    @Test
    fun testDatabaseKeyManagerGeneratesAndPersistsPassphrase() {
        val pass1 = keyManager.getOrCreatePassphrase()
        assertEquals(32, pass1.size)

        // A new instance reads and decrypts the same persisted passphrase
        val anotherManager = DatabaseKeyManager(context)
        val pass2 = anotherManager.getOrCreatePassphrase()
        assertArrayEquals(pass1, pass2)
    }

    @Test
    fun testUserProfileDaoCrud() = runBlocking {
        val dao = database.userProfileDao()
        assertNull(dao.getProfile())

        val profile = UserProfileEntity(
            id = 1,
            name = "Alex Mercer",
            goals = "Interview prep and clarity",
            preferencesJson = "{\"theme\":\"system\"}",
            isOnboarded = true,
            createdAt = 1700000000000L,
            updatedAt = 1700000001000L
        )

        dao.upsertProfile(profile)

        val retrieved = dao.getProfile()
        assertNotNull(retrieved)
        assertEquals("Alex Mercer", retrieved?.name)
        assertEquals("Interview prep and clarity", retrieved?.goals)
        assertTrue(retrieved?.isOnboarded == true)

        val flowResult = dao.getProfileFlow().first()
        assertEquals("Alex Mercer", flowResult?.name)

        val updated = profile.copy(name = "Alex Mercer, Senior")
        dao.upsertProfile(updated)
        assertEquals("Alex Mercer, Senior", dao.getProfile()?.name)

        dao.deleteAll()
        assertNull(dao.getProfile())
    }

    @Test
    fun testInstalledModelDaoCrud() = runBlocking {
        val dao = database.installedModelDao()
        val model = InstalledModelEntity(
            id = "gemma-4-e2b-it-litertlm",
            role = "CHAT",
            runtime = "LITERTLM",
            displayName = "Gemma 4 E2B Instruct",
            fileName = "gemma-4-E2B-it.litertlm",
            path = "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm",
            sizeBytes = 2588147712L,
            sha256 = "dummy_sha256_hash",
            status = "READY",
            license = "Gemma Terms of Use",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm"
        )

        dao.upsertModel(model)

        val retrieved = dao.getModel("gemma-4-e2b-it-litertlm")
        assertNotNull(retrieved)
        assertEquals("Gemma 4 E2B Instruct", retrieved?.displayName)
        assertEquals("CHAT", retrieved?.role)

        val chatModels = dao.getModelsByRole("CHAT")
        assertEquals(1, chatModels.size)
        assertEquals("gemma-4-e2b-it-litertlm", chatModels[0].id)

        val flowModels = dao.getAllModelsFlow().first()
        assertEquals(1, flowModels.size)

        dao.deleteModel("gemma-4-e2b-it-litertlm")
        assertNull(dao.getModel("gemma-4-e2b-it-litertlm"))
    }

    @Test
    fun testSessionAndTurnDaoCrud() = runBlocking {
        val sessionDao = database.sessionDao()
        val turnDao = database.turnDao()

        val session = SessionEntity(
            id = "sess_001",
            type = "CHAT",
            mode = "FREE_CONVERSATION",
            summary = "System Design Discussion",
            startedAt = 1700001000000L,
            endedAt = null,
            status = "ACTIVE"
        )

        sessionDao.insertSession(session)
        val fetchedSession = sessionDao.getSession("sess_001")
        assertNotNull(fetchedSession)
        assertEquals("System Design Discussion", fetchedSession?.summary)

        val turn1 = TurnEntity(
            id = "turn_001",
            sessionId = "sess_001",
            turnIndex = 0,
            role = "USER",
            text = "How do we scale write-heavy databases?",
            sourceLabel = "User input",
            recordingId = null,
            createdAt = 1700001005000L
        )

        val turn2 = TurnEntity(
            id = "turn_002",
            sessionId = "sess_001",
            turnIndex = 1,
            role = "ASSISTANT",
            text = "Partitioning, write buffers (LSM trees), and sharding are standard strategies.",
            sourceLabel = "Model knowledge",
            recordingId = null,
            createdAt = 1700001008000L
        )

        turnDao.insertTurn(turn1)
        turnDao.insertTurn(turn2)

        val turns = turnDao.getTurnsForSession("sess_001")
        assertEquals(2, turns.size)
        assertEquals("USER", turns[0].role)
        assertEquals("ASSISTANT", turns[1].role)

        val completedSession = session.copy(status = "COMPLETED", endedAt = 1700001015000L)
        sessionDao.updateSession(completedSession)
        assertEquals("COMPLETED", sessionDao.getSession("sess_001")?.status)
        assertEquals(0, sessionDao.getActiveSessions().size)

        turnDao.deleteTurnsForSession("sess_001")
        assertEquals(0, turnDao.getTurnsForSession("sess_001").size)
    }

    @Test
    fun testDatabaseFileIsEncryptedOnDisk() = runBlocking {
        val dao = database.userProfileDao()
        dao.upsertProfile(
            UserProfileEntity(
                id = 1,
                name = "Secret Agent",
                goals = "Top Secret Goals",
                preferencesJson = "{}",
                isOnboarded = true,
                createdAt = 1000L,
                updatedAt = 2000L
            )
        )

        database.close()

        val dbFile = context.getDatabasePath(dbName)
        assertTrue("Database file should exist", dbFile.exists())
        assertTrue("Database file should have non-zero size", dbFile.length() > 0)

        // Read raw header (first 16 bytes)
        val header = ByteArray(16)
        FileInputStream(dbFile).use { it.read(header) }
        val headerStr = String(header)

        // Plain SQLite file always starts with "SQLite format 3\000"
        assertFalse(
            "Database file must NOT have plain SQLite header (should be ciphertext)",
            headerStr.startsWith("SQLite format 3")
        )

        // Verify that standard plain SQLite fails to open the encrypted database
        var failedToOpenWithoutKey = false
        try {
            val plainDb = android.database.sqlite.SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
            val cursor = plainDb.rawQuery("SELECT count(*) FROM user_profile", null)
            cursor.moveToFirst()
            cursor.close()
            plainDb.close()
        } catch (e: Exception) {
            failedToOpenWithoutKey = true
        }
        assertTrue("Opening encrypted database without key must fail", failedToOpenWithoutKey)

        // Reopen with the correct SQLCipher key and verify profile is intact
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)
        val reopenedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()

        val retrieved = reopenedDb.userProfileDao().getProfile()
        assertEquals("Secret Agent", retrieved?.name)
        reopenedDb.close()
    }

    @Test
    fun testSchemaVersion1CreationAndValidation() {
        val testDbName = "test_schema_v1.db"
        context.deleteDatabase(testDbName)

        val db = migrationHelper.createDatabase(testDbName, 1)
        assertNotNull(db)
        db.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration1To2() {
        val testDbName = "test_migration_1_2.db"
        context.deleteDatabase(testDbName)

        val dbV1 = migrationHelper.createDatabase(testDbName, 1)
        dbV1.execSQL(
            "INSERT INTO user_profile (id, name, goals, preferences_json, is_onboarded, created_at, updated_at) VALUES (1, 'User 1', 'Goal', '{}', 1, 1000, 2000)"
        )
        dbV1.close()

        val dbV2 = migrationHelper.runMigrationsAndValidate(testDbName, 2, true, AppDatabase.MIGRATION_1_2)
        val cursor = dbV2.query("SELECT name FROM user_profile WHERE id = 1")
        assertTrue(cursor.moveToFirst())
        assertEquals("User 1", cursor.getString(0))
        cursor.close()

        // Verify new tables are accessible
        val recCursor = dbV2.query("SELECT count(*) FROM recording")
        assertTrue(recCursor.moveToFirst())
        assertEquals(0, recCursor.getInt(0))
        recCursor.close()

        dbV2.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testRecordingAndSpeechReportCrudAndCascadeDelete() = runBlocking {
        val recDao = database.recordingDao()
        val wordDao = database.transcriptWordDao()
        val reportDao = database.speechReportDao()
        val obsDao = database.speechObservationDao()

        val rec = RecordingEntity(
            id = "rec_001",
            path = "/data/local/tmp/rec_001.encwav",
            durationMs = 45000L,
            sampleRate = 16000,
            fileSizeBytes = 1440000L,
            createdAt = 10000L,
            retentionDeadline = 20000L
        )
        recDao.insertRecording(rec)

        val retrievedRec = recDao.getRecording("rec_001")
        assertNotNull(retrievedRec)
        assertEquals(45000L, retrievedRec?.durationMs)

        val words = listOf(
            TranscriptWordEntity(recordingId = "rec_001", wordIndex = 0, text = "Hello", startMs = 0L, endMs = 500L, confidence = 0.95f),
            TranscriptWordEntity(recordingId = "rec_001", wordIndex = 1, text = "world", startMs = 600L, endMs = 1100L, confidence = 0.98f)
        )
        wordDao.insertWords(words)
        val retrievedWords = wordDao.getWordsForRecording("rec_001")
        assertEquals(2, retrievedWords.size)
        assertEquals("Hello", retrievedWords[0].text)

        val report = SpeechReportEntity(
            id = "rep_001",
            recordingId = "rec_001",
            sessionId = null,
            metricsJson = "{\"metricsVersion\":1}",
            metricsVersion = 1,
            asrModelId = "whisper-base-en",
            createdAt = 11000L
        )
        reportDao.insertReport(report)
        assertNotNull(reportDao.getReport("rep_001"))

        val obs = listOf(
            SpeechObservationEntity(
                reportId = "rep_001",
                startMs = 0L,
                endMs = 500L,
                kind = "POSITIVE",
                metricKey = "pace",
                text = "Consistent speaking rate"
            )
        )
        obsDao.insertObservations(obs)
        assertEquals(1, obsDao.getObservationsForReport("rep_001").size)

        // Cascade delete on recording deletes words, report, and observations
        recDao.deleteRecording("rec_001")
        assertNull(recDao.getRecording("rec_001"))
        assertEquals(0, wordDao.getWordsForRecording("rec_001").size)
        assertNull(reportDao.getReport("rep_001"))
        assertEquals(0, obsDao.getObservationsForReport("rep_001").size)
    }

    @Test
    fun testRecordingRepositoryEndToEndAndRetention() = runBlocking {
        val repo = RecordingRepositoryImpl(
            context = context,
            recordingDao = database.recordingDao(),
            transcriptWordDao = database.transcriptWordDao(),
            speechReportDao = database.speechReportDao(),
            speechObservationDao = database.speechObservationDao()
        )

        // Create a dummy audio file in cache
        val dummyAudio = File(context.cacheDir, "test_dummy_audio.encwav")
        dummyAudio.writeBytes(ByteArray(1024))
        assertTrue(dummyAudio.exists())

        val words = listOf(
            AsrWord("Testing", 0L, 500L, 0.99f),
            AsrWord("repository", 550L, 1200L, 0.98f)
        )
        val segments = listOf(
            SpeechSegment(0L, 1500L, isSpeech = true)
        )
        val dummyPcm = ShortArray(16000 * 2) { 0 }

        val report = SpeechMetricsCalculator.compute(
            pcm = dummyPcm,
            sampleRate = 16000,
            totalDurationMs = 2000L,
            segments = segments,
            words = words,
            capabilities = AsrCapabilities(
                wordTimestamps = true,
                confidence = true,
                punctuation = true,
                keepsFillers = true
            )
        )

        val item = RecordingItem(
            id = "rec_repo_test",
            filePath = dummyAudio.absolutePath,
            durationMs = 30000L,
            sampleRate = 16000,
            fileSizeBytes = 1024L,
            createdAt = 1000L,
            retentionDeadline = 5000L // Expired if current time > 5000L
        )

        val reportId = repo.saveRecording(item, words, report, "whisper-base-en")
        assertNotNull(reportId)

        val fetchedRec = repo.getRecording("rec_repo_test")
        assertNotNull(fetchedRec)
        assertEquals(30000L, fetchedRec?.durationMs)

        val fetchedWords = repo.getTranscriptWords("rec_repo_test")
        assertEquals(2, fetchedWords.size)
        assertEquals("Testing", fetchedWords[0].word)

        val fetchedReport = repo.getSpeechReport("rec_repo_test")
        assertNotNull(fetchedReport)
        assertTrue((fetchedReport?.pace?.value?.overallWpm ?: 0.0) > 0.0)

        // Enforce retention at time = 6000L (should expire rec_repo_test)
        val deletedCount = repo.enforceRetentionPolicy(currentTimeMs = 6000L)
        assertEquals(1, deletedCount)
        assertNull(repo.getRecording("rec_repo_test"))
        assertFalse("Audio file must be deleted on disk", dummyAudio.exists())
    }

    @Test
    fun testMigration2To3() {
        val testDbName = "test_migration_2_3.db"
        context.deleteDatabase(testDbName)

        val dbV2 = migrationHelper.createDatabase(testDbName, 2)
        dbV2.execSQL(
            "INSERT INTO recording (id, path, duration_ms, sample_rate, file_size_bytes, created_at) VALUES ('rec_mig_23', '/path/to/audio', 10000, 16000, 1024, 1000)"
        )
        dbV2.close()

        val dbV3 = migrationHelper.runMigrationsAndValidate(testDbName, 3, true, AppDatabase.MIGRATION_2_3)
        val cursor = dbV3.query("SELECT id FROM recording WHERE id = 'rec_mig_23'")
        assertTrue(cursor.moveToFirst())
        assertEquals("rec_mig_23", cursor.getString(0))
        cursor.close()

        // Verify assessment table is created and operational
        val assessCursor = dbV3.query("SELECT count(*) FROM assessment")
        assertTrue(assessCursor.moveToFirst())
        assertEquals(0, assessCursor.getInt(0))
        assessCursor.close()

        dbV3.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testAssessmentDaoAndRepositoryOperations() = runBlocking {
        val evalRepo = EvaluationRepositoryImpl(database.assessmentDao(), dispatchers = AppDispatchers.platform())

        // 1. Create a parent recording
        val recDao = database.recordingDao()
        recDao.insertRecording(
            RecordingEntity(
                id = "rec_eval_test",
                path = "/data/audio/rec_eval_test.encwav",
                durationMs = 45000L,
                sampleRate = 16000,
                fileSizeBytes = 2048L,
                createdAt = 1000L
            )
        )

        // 2. Insert validated assessment record with E15 fields
        val record = AssessmentRecord(
            id = "assess_001",
            turnId = "",
            kind = AssessmentKind.COMMUNICATION,
            rubricId = "rubric-communication-f4",
            rubricVersion = "1.0.0",
            packId = "pack-communication-mastery",
            packVersion = "1.0.0",
            promptVersion = "1.0.0",
            modelId = "qwen2.5-3b-instruct",
            samplingParameters = "{\"temp\":0.7,\"top_p\":0.9}",
            evidence = listOf("verbatim user quote here"),
            confidence = AssessmentConfidence.MEDIUM,
            report = EvaluationReport(
                dimensions = listOf(
                    DimensionScore("clarity", 4, listOf("verbatim user quote here"), "Clear delivery")
                ),
                exerciseId = "ex-concise-summary"
            ),
            createdAtMs = 5000L
        )

        val saveRes = evalRepo.saveAssessment(record, recordingId = "rec_eval_test")
        assertTrue(saveRes is com.assistant.domain.common.DomainResult.Success)

        // 3. Query back by ID
        val retrieved = evalRepo.getAssessment("assess_001")
        assertNotNull(retrieved)
        assertEquals("rubric-communication-f4", retrieved?.rubricId)
        assertEquals("pack-communication-mastery", retrieved?.packId)
        assertEquals("qwen2.5-3b-instruct", retrieved?.modelId)
        assertEquals(AssessmentConfidence.MEDIUM, retrieved?.confidence)
        assertEquals(1, retrieved?.evidence?.size)
        assertEquals("verbatim user quote here", retrieved?.evidence?.first())
        assertEquals(1, retrieved?.report?.dimensions?.size)
        assertEquals(4, retrieved?.report?.dimensions?.first()?.band)

        // 4. Query by recording ID
        val byRec = evalRepo.getAssessmentsForRecording("rec_eval_test")
        assertEquals(1, byRec.size)
        assertEquals("assess_001", byRec[0].id)
        // The recording counts as having AI feedback, and the assessment as spoken (PLAN.md U2a, U2c).
        assertEquals(setOf("rec_eval_test"), evalRepo.observeAssessedRecordingIds().first())
        assertEquals(com.assistant.domain.evaluation.AnswerMode.SPOKEN, byRec[0].answerMode)

        // 5. Test observe flow
        val flowList = evalRepo.observeAssessmentsForRecording("rec_eval_test").first()
        assertEquals(1, flowList.size)

        // 6. Test foreign key on delete recording: recording_id should become NULL, assessment row retained
        recDao.deleteRecording("rec_eval_test")
        assertNull(recDao.getRecording("rec_eval_test"))

        val assessAfterDelete = database.assessmentDao().getAssessmentById("assess_001")
        assertNotNull("Assessment should still exist after parent recording deletion", assessAfterDelete)
        assertNull("recording_id foreign key should be set to null on delete", assessAfterDelete?.recordingId)

        // 7. Delete assessment directly
        val delRes = evalRepo.deleteAssessment("assess_001")
        assertTrue(delRes is com.assistant.domain.common.DomainResult.Success)
        assertNull(evalRepo.getAssessment("assess_001"))
    }

    @Test
    fun testMigration4To5() {
        val testDbName = "test_migration_4_5.db"
        context.deleteDatabase(testDbName)

        val dbV4 = migrationHelper.createDatabase(testDbName, 4)
        dbV4.execSQL(
            "INSERT INTO document (id, title, category, format, path, status, created_at) VALUES ('doc_mig_45', 'Doc 1', 'notes', 'TXT', '/path/doc1.txt', 'READY', 1000)"
        )
        dbV4.close()

        val dbV5 = migrationHelper.runMigrationsAndValidate(testDbName, 5, true, AppDatabase.MIGRATION_4_5)
        val cursor = dbV5.query("SELECT id FROM document WHERE id = 'doc_mig_45'")
        assertTrue(cursor.moveToFirst())
        assertEquals("doc_mig_45", cursor.getString(0))
        cursor.close()

        // Verify the 6 new tables exist and are functional
        listOf("skill", "skill_observation", "memory_item", "memory_evidence", "review_card", "exercise_attempt").forEach { table ->
            val tableCursor = dbV5.query("SELECT count(*) FROM $table")
            assertTrue("Table $table must exist and return count", tableCursor.moveToFirst())
            assertEquals(0, tableCursor.getInt(0))
            tableCursor.close()
        }

        dbV5.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration5To6KeepsDataAndAddsLearningTrackPreference() {
        val testDbName = "test_migration_5_6.db"
        context.deleteDatabase(testDbName)

        val dbV5 = migrationHelper.createDatabase(testDbName, 5)
        dbV5.execSQL(
            "INSERT INTO user_profile (id, name, goals, preferences_json, is_onboarded, created_at, updated_at) VALUES (1, 'M10User', 'Interviews', '{}', 1, 1000, 1000)"
        )
        dbV5.execSQL(
            "INSERT INTO skill (id, category, name, level, is_provisional, observation_count, session_count, spread, trend, last_assessed_at) VALUES ('clarity', 'COMMUNICATION', 'Clarity', 3.5, 0, 4, 2, 0.5, 'STABLE', 1000)"
        )
        dbV5.close()

        val dbV6 = migrationHelper.runMigrationsAndValidate(testDbName, 6, true, AppDatabase.MIGRATION_5_6)
        dbV6.query("SELECT name FROM user_profile WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("M10User", c.getString(0))
        }
        dbV6.query("SELECT level FROM skill WHERE id = 'clarity'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(3.5, c.getDouble(0), 0.0)
        }
        dbV6.query("SELECT count(*) FROM learning_track_preference").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        dbV6.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration6To7KeepsDocumentsAndAddsAnalysisColumns() {
        val testDbName = "test_migration_6_7.db"
        context.deleteDatabase(testDbName)

        val dbV6 = migrationHelper.createDatabase(testDbName, 6)
        dbV6.execSQL(
            "INSERT INTO document (id, title, category, format, path, status, failure_reason, created_at) VALUES ('doc_67', 'Notes', 'user notes', 'TXT', '/d', 'READY', NULL, 1000)"
        )
        dbV6.close()

        val dbV7 = migrationHelper.runMigrationsAndValidate(testDbName, 7, true, AppDatabase.MIGRATION_6_7)
        dbV7.query("SELECT title, metadata_json, quality_json FROM document WHERE id = 'doc_67'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Notes", c.getString(0))
            assertTrue(c.isNull(1))
            assertTrue(c.isNull(2))
        }
        dbV7.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration7To8KeepsAttemptsAndAddsTheStoryBank() {
        val testDbName = "test_migration_7_8.db"
        context.deleteDatabase(testDbName)

        val dbV7 = migrationHelper.createDatabase(testDbName, 7)
        dbV7.execSQL("INSERT INTO exercise_attempt (id, exercise_id, session_id, completed_at, score, notes) VALUES ('att_78', 'star_story', NULL, 1000, NULL, NULL)")
        dbV7.close()

        val dbV8 = migrationHelper.runMigrationsAndValidate(testDbName, 8, true, AppDatabase.MIGRATION_7_8)
        dbV8.query("SELECT exercise_id, story_id FROM exercise_attempt WHERE id = 'att_78'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("star_story", c.getString(0))
            assertTrue(c.isNull(1))
        }
        dbV8.execSQL("INSERT INTO story (id, title, type, notes, created_at, updated_at, archived) VALUES ('s1', 'Launch night', 'MOMENT', '', 1, 1, 0)")
        dbV8.query("SELECT COUNT(*) FROM story").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        dbV8.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration8To9KeepsSkillsAndAddsDismissedSkills() {
        val testDbName = "test_migration_8_9.db"
        context.deleteDatabase(testDbName)

        val dbV8 = migrationHelper.createDatabase(testDbName, 8)
        dbV8.execSQL("INSERT INTO skill (id, category, name, level, is_provisional, observation_count, session_count, spread, trend, last_assessed_at) VALUES ('clarity', 'COMMUNICATION', 'Clarity', 3.0, 0, 5, 3, 0.4, 'STABLE', 1000)")
        dbV8.close()

        val dbV9 = migrationHelper.runMigrationsAndValidate(testDbName, 9, true, AppDatabase.MIGRATION_8_9)
        dbV9.query("SELECT name, level FROM skill WHERE id = 'clarity'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Clarity", c.getString(0))
            assertEquals(3.0, c.getDouble(1), 1e-9)
        }
        dbV9.query("SELECT COUNT(*) FROM dismissed_skill").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        dbV9.execSQL("INSERT INTO dismissed_skill (skill_id, dismissed_at) VALUES ('clarity', 2000)")
        dbV9.query("SELECT dismissed_at FROM dismissed_skill WHERE skill_id = 'clarity'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(2000L, c.getLong(0))
        }
        dbV9.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration9To10KeepsDataAndAddsRecommendationChoices() {
        val testDbName = "test_migration_9_10.db"
        context.deleteDatabase(testDbName)

        val dbV9 = migrationHelper.createDatabase(testDbName, 9)
        dbV9.execSQL("INSERT INTO dismissed_skill (skill_id, dismissed_at) VALUES ('clarity', 2000)")
        dbV9.close()

        val dbV10 = migrationHelper.runMigrationsAndValidate(testDbName, 10, true, AppDatabase.MIGRATION_9_10)
        dbV10.query("SELECT dismissed_at FROM dismissed_skill WHERE skill_id = 'clarity'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(2000L, c.getLong(0))
        }
        dbV10.execSQL("INSERT INTO recommendation_choice (id, activity_id, kind, at, reason_key) VALUES ('c1', 'drill:no_fillers', 'NOT_TODAY', 3000, 'WeakSkill')")
        dbV10.query("SELECT kind, reason_key FROM recommendation_choice WHERE id = 'c1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("NOT_TODAY", c.getString(0))
            assertEquals("WeakSkill", c.getString(1))
        }
        dbV10.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testADismissedSkillStaysDismissedWhenTheSkillIsRewrittenAndClearsWithEverythingElse() = runBlocking {
        val repo = com.assistant.data.learning.LearningRepositoryImpl(
            database.skillDao(), database.memoryDao(), database.reviewCardDao(), database.exerciseAttemptDao(),
            AppDispatchers.platform()
        )
        val skill = com.assistant.domain.learning.Skill(
            "clarity", com.assistant.domain.learning.SkillCategory.COMMUNICATION, "Clarity",
            level = 3.0, isProvisional = false, observationCount = 5, sessionCount = 3
        )
        repo.saveSkill(skill)
        repo.dismissSkill("clarity", 5_000L)
        repo.saveSkill(skill.copy(level = 2.5))

        val dismissed = repo.getSkillsFlow().first().single()
        assertTrue(dismissed.isDismissed)
        assertEquals(2.5, dismissed.level!!, 1e-9)

        repo.restoreSkill("clarity")
        assertFalse(repo.getSkillsFlow().first().single().isDismissed)

        repo.dismissSkill("clarity", 6_000L)
        repo.clearAll()
        repo.saveSkill(skill)
        assertFalse(repo.getSkillsFlow().first().single().isDismissed)
    }

    @Test
    fun testDeletingAStoryKeepsItsTellingsAsOrdinaryAttempts() = runBlocking {
        val now = 1_000L
        database.storyDao().upsertStory(
            com.assistant.data.db.entity.StoryEntity("s1", "Launch night", "MOMENT", "", now, now, false)
        )
        database.exerciseAttemptDao().insertAttempt(
            com.assistant.data.db.entity.ExerciseAttemptEntity("a1", "story_tell_moment", null, now, storyId = "s1")
        )

        database.storyDao().deleteStory("s1")

        assertEquals(null, database.storyDao().getStory("s1"))
        val attempt = database.exerciseAttemptDao().getAllAttempts().single { it.id == "a1" }
        assertEquals(null, attempt.storyId)
    }

    @Test
    fun testLearningPreferencesRepositoryRoundTripOnRealDatabase() = runBlocking {
        val repo = com.assistant.data.learning.LearningPreferencesRepositoryImpl(database.learningPreferenceDao())
        assertEquals(null, repo.get())

        val prefs = com.assistant.domain.learning.LearningPreferences.DEFAULT
            .withWeight(com.assistant.domain.common.FocusArea.STORYTELLING, 40)
            .withObjective(com.assistant.domain.common.LearningObjective.STRUCTURE_ANSWERS, true)
        assertTrue(repo.save(prefs) is com.assistant.domain.common.DomainResult.Success)
        assertEquals(prefs, repo.get())
    }

    @Test
    fun testMigration3To4() {
        val testDbName = "test_migration_3_4.db"
        context.deleteDatabase(testDbName)

        val dbV3 = migrationHelper.createDatabase(testDbName, 3)
        dbV3.execSQL(
            "INSERT INTO assessment (id, kind, rubric_id, rubric_version, pack_id, pack_version, prompt_version, model_id, sampling_parameters, evidence_json, confidence, report_json, created_at) VALUES ('assess_34', 'COMMUNICATION', 'rubric-1', '1.0', 'pack-1', '1.0', '1.0', 'mod-1', '{}', '[]', 'HIGH', '{}', 1000)"
        )
        dbV3.close()

        val dbV4 = migrationHelper.runMigrationsAndValidate(testDbName, 4, true, AppDatabase.MIGRATION_3_4)
        dbV4.query("SELECT id FROM assessment WHERE id = 'assess_34'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("assess_34", cursor.getString(0))
        }
        listOf("document", "chunk", "chunk_fts").forEach { table ->
            dbV4.query("SELECT count(*) FROM $table").use { c ->
                assertTrue("Table $table must exist", c.moveToFirst())
            }
        }
        dbV4.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testMigration1To5FullUpgradeWithDataPreserved() {
        val testDbName = "test_migration_1_5.db"
        context.deleteDatabase(testDbName)

        val dbV1 = migrationHelper.createDatabase(testDbName, 1)
        dbV1.execSQL(
            "INSERT INTO user_profile (id, name, goals, preferences_json, is_onboarded, created_at, updated_at) VALUES (1, 'M2User', 'Backend Lead', '{}', 1, 1000, 1000)"
        )
        dbV1.execSQL(
            "INSERT INTO installed_model (id, role, runtime, display_name, file_name, path, size_bytes, sha256, status, license) VALUES ('mod-1', 'CHAT', 'litertlm', 'Gemma 4', 'gemma.litertlm', '/path/gemma.litertlm', 1000, 'sha', 'INSTALLED', 'Apache-2.0')"
        )
        dbV1.execSQL(
            "INSERT INTO session (id, type, mode, pack_id, pack_version, state_json, summary, started_at, ended_at, status) VALUES ('sess-v1', 'CHAT', 'free_chat', 'pack-1', '1.0', NULL, 'M2 Chat', 1000, NULL, 'COMPLETED')"
        )
        dbV1.execSQL(
            "INSERT INTO turn (id, session_id, turn_index, role, text, created_at) VALUES ('turn-v1', 'sess-v1', 0, 'USER', 'Hello M2', 1000)"
        )
        dbV1.close()

        val dbV5 = migrationHelper.runMigrationsAndValidate(
            testDbName,
            5,
            true,
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5
        )

        dbV5.query("SELECT name, goals FROM user_profile WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("M2User", c.getString(0))
            assertEquals("Backend Lead", c.getString(1))
        }
        dbV5.query("SELECT id FROM installed_model WHERE id = 'mod-1'").use { c ->
            assertTrue(c.moveToFirst())
        }
        dbV5.query("SELECT summary FROM session WHERE id = 'sess-v1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("M2 Chat", c.getString(0))
        }
        dbV5.query("SELECT text FROM turn WHERE id = 'turn-v1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Hello M2", c.getString(0))
        }

        dbV5.close()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testLearningRepositoryAndDaosEndToEnd() = runBlocking {
        val repo = LearningRepositoryImpl(
            skillDao = database.skillDao(),
            memoryDao = database.memoryDao(),
            reviewCardDao = database.reviewCardDao(),
            exerciseAttemptDao = database.exerciseAttemptDao(),
            dispatchers = AppDispatchers.platform()
        )

        // Pre-requisite: insert parent session
        database.sessionDao().insertSession(
            SessionEntity(
                id = "session_learn_1",
                type = "INTERVIEW",
                mode = "TECHNICAL",
                status = "COMPLETED",
                startedAt = 1000L,
                endedAt = 2000L
            )
        )

        // 1. Skill & Observations
        val skill = Skill(
            id = "clarity",
            category = SkillCategory.COMMUNICATION,
            name = "Clarity",
            level = 3.8,
            isProvisional = false,
            observationCount = 4,
            sessionCount = 2,
            spread = 0.25,
            trend = SkillTrend.IMPROVING,
            lastAssessedAt = 2000L
        )
        repo.saveSkill(skill)

        val savedSkill = repo.getSkill("clarity").first()
        assertNotNull(savedSkill)
        assertEquals("Clarity", savedSkill?.name)
        assertEquals(3.8, savedSkill?.level!!, 0.01)
        assertFalse(savedSkill.isProvisional)

        val obs = SkillObservation(
            id = "obs_1",
            skillId = "clarity",
            sessionId = "session_learn_1",
            score = 4.0,
            timestamp = 2000L,
            evidence = "Structured explanation with clear transitions."
        )
        repo.recordObservations(listOf(obs))

        val skillObs = repo.getObservationsForSkill("clarity")
        assertEquals(1, skillObs.size)
        assertEquals("obs_1", skillObs[0].id)
        assertEquals(4.0, skillObs[0].score, 0.01)

        // 2. Personal Memory Item & Evidence
        val memItem = MemoryItem(
            id = "mem_1",
            type = MemoryItemType.GOAL,
            status = MemoryItemStatus.CONFIRMED,
            content = "Target Staff Engineer promotion within 12 months",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        repo.saveMemoryItem(memItem)

        val confirmedItems = repo.getConfirmedMemoryItems()
        assertEquals(1, confirmedItems.size)
        assertEquals("mem_1", confirmedItems[0].id)
        assertEquals(MemoryItemType.GOAL, confirmedItems[0].type)

        val evidence = MemoryEvidence(
            id = "ev_1",
            memoryItemId = "mem_1",
            sessionId = "session_learn_1",
            excerpt = "I am focusing on staff level leadership and system architecture.",
            timestamp = 2000L,
            quality = EvidenceQuality.UNRATED
        )
        repo.addMemoryEvidence(listOf(evidence))

        val fetchedEvidence = repo.getEvidenceForMemoryItem("mem_1")
        assertEquals(1, fetchedEvidence.size)
        assertEquals("ev_1", fetchedEvidence[0].id)

        // Update status to REJECTED (suppressed)
        repo.updateMemoryItemStatus("mem_1", MemoryItemStatus.REJECTED)
        val confirmedAfterReject = repo.getConfirmedMemoryItems()
        assertTrue("Rejected item must not appear in confirmed items", confirmedAfterReject.isEmpty())

        // 3. Spaced Repetition Review Card
        val card = ReviewCard(
            id = "rc_1",
            skillId = "clarity",
            box = 1,
            nextReviewDue = 5000L
        )
        repo.saveReviewCard(card)

        val dueCards = repo.getDueReviewCards(nowMs = 6000L)
        assertEquals(1, dueCards.size)
        assertEquals("rc_1", dueCards[0].id)

        // 4. Exercise Attempt
        val attempt = ExerciseAttempt(
            id = "att_1",
            exerciseId = "explain_60s",
            sessionId = "session_learn_1",
            completedAt = 2500L,
            score = 4.0,
            notes = "Spoke smoothly within time"
        )
        repo.recordExerciseAttempt(attempt)

        val attempts = repo.getExerciseAttempts()
        assertEquals(1, attempts.size)
        assertEquals("explain_60s", attempts[0].exerciseId)

        // 5. Clear All
        repo.clearAll()
        assertTrue(repo.getConfirmedMemoryItems().isEmpty())
        assertTrue(repo.getExerciseAttempts().isEmpty())
    }
}
