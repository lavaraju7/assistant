package com.assistant.data.profile

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.entity.DocumentEntity
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.db.entity.RecordingEntity
import com.assistant.data.db.entity.SessionEntity
import com.assistant.data.db.entity.SkillEntity
import com.assistant.data.db.entity.TurnEntity
import com.assistant.data.db.entity.UserProfileEntity
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.domain.common.DomainResult
import com.assistant.domain.interview.InterviewPreferencesRepository
import com.assistant.domain.interview.InterviewerStyle
import com.assistant.domain.profile.EncryptedAudioHelper
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.domain.speech.metrics.FillerLexicon
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
class DevicePersonalDataManagerTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var personalDataManager: PersonalDataManagerImpl
    private val dbName = "device_personal_data_test.db"

    private var wipeCalled = false

    private val fakeAudioHelper = object : EncryptedAudioHelper {
        override suspend fun decryptRecordingToWavStream(
            encryptedPath: String,
            sampleRate: Int,
            outputStream: OutputStream
        ): Boolean {
            outputStream.write("RIFF_WAV_DATA".toByteArray())
            return true
        }

        override suspend fun wipeAudioKeysAndFiles() {
            wipeCalled = true
            File(context.filesDir, "recordings").deleteRecursively()
        }
    }

    private val fakeSpeechSettings = object : SpeechSettingsRepository {
        private val lexiconFlow = MutableStateFlow(FillerLexicon.DEFAULT)
        private val retentionFlow = MutableStateFlow(AudioRetentionPolicy.KEEP_FOREVER)
        private val pauseFlow = MutableStateFlow(300L)
        private val extendedFlow = MutableStateFlow(1500L)

        override val fillerLexicon: Flow<FillerLexicon> = lexiconFlow
        override val audioRetentionPolicy: Flow<AudioRetentionPolicy> = retentionFlow
        override val pauseThresholdMs: Flow<Long> = pauseFlow
        override val extendedSilenceThresholdMs: Flow<Long> = extendedFlow

        override suspend fun getFillerLexicon(): FillerLexicon = lexiconFlow.value
        override suspend fun getAudioRetentionPolicy(): AudioRetentionPolicy = retentionFlow.value
        override suspend fun getPauseThresholdMs(): Long = pauseFlow.value
        override suspend fun setPauseThresholdMs(ms: Long) { pauseFlow.value = ms }
        override suspend fun getExtendedSilenceThresholdMs(): Long = extendedFlow.value
        override suspend fun setExtendedSilenceThresholdMs(ms: Long) { extendedFlow.value = ms }

        override suspend fun addUnambiguousFiller(word: String) {}
        override suspend fun addContextDependentFiller(phrase: String) {}
        override suspend fun removeFiller(phrase: String) {}
        override suspend fun resetFillerLexicon() {
            lexiconFlow.value = FillerLexicon.DEFAULT
        }

        override suspend fun setAudioRetentionPolicy(policy: AudioRetentionPolicy) {
            retentionFlow.value = policy
        }

        private val coachLevelFlow = MutableStateFlow(LiveCoachLevel.GENTLE)
        private val vibrationFlow = MutableStateFlow(false)
        override val liveCoachLevel: Flow<LiveCoachLevel> = coachLevelFlow
        override val liveCoachVibration: Flow<Boolean> = vibrationFlow
        override suspend fun getLiveCoachLevel(): LiveCoachLevel = coachLevelFlow.value
        override suspend fun setLiveCoachLevel(level: LiveCoachLevel) { coachLevelFlow.value = level }
        override suspend fun getLiveCoachVibration(): Boolean = vibrationFlow.value
        override suspend fun setLiveCoachVibration(enabled: Boolean) { vibrationFlow.value = enabled }
    }

    private val fakeInterviewPreferences = object : InterviewPreferencesRepository {
        override suspend fun styleFor(sessionMode: String): InterviewerStyle? = null
        override suspend fun setStyle(sessionMode: String, style: InterviewerStyle?) = Unit
        override suspend fun liveCoachInInterviews(): Boolean = false
        override suspend fun setLiveCoachInInterviews(enabled: Boolean) = Unit
        override suspend fun reset() = Unit
    }

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
        wipeCalled = false

        val keyManager = DatabaseKeyManager(context)
        val factory = SupportOpenHelperFactory(keyManager.getOrCreatePassphrase())

        database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()

        personalDataManager = PersonalDataManagerImpl(
            context = context,
            database = database,
            encryptedAudioHelper = fakeAudioHelper,
            speechSettingsRepository = fakeSpeechSettings,
            interviewPreferencesRepository = fakeInterviewPreferences,
            coachingPackRepository = object : com.assistant.domain.evaluation.CoachingPackRepository {
                override fun getInstalledPacks() = kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.evaluation.CoachingPack>())
                override suspend fun getPack(id: String, version: String?) = null
                override fun getActivePack() = kotlinx.coroutines.flow.flowOf(null)
                override suspend fun setActivePack(id: String, version: String) = com.assistant.domain.common.DomainResult.Success(Unit)
                override suspend fun installPack(jsonContent: String) = com.assistant.domain.common.DomainResult.Failure("unused")
                override suspend fun deletePack(id: String, version: String) = com.assistant.domain.common.DomainResult.Success(Unit)
            },
            dispatchers = AppDispatchers.platform()
        )
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun testExportZipAndDeleteEverythingLeavesNoUserData() = runBlocking {
        // Seed personal data across tables & files
        database.userProfileDao().upsertProfile(
            UserProfileEntity(name = "Alex", goals = "Master distributed systems", isOnboarded = true)
        )
        database.sessionDao().insertSession(
            SessionEntity(id = "sess-1", type = "INTERVIEW", mode = "technical", packId = "pack-tech", packVersion = "1.0.0")
        )
        database.turnDao().insertTurn(
            TurnEntity(id = "turn-1", sessionId = "sess-1", turnIndex = 0, role = "USER", text = "CAP theorem explains trade-offs.")
        )
        database.recordingDao().insertRecording(
            RecordingEntity(
                id = "rec-1",
                path = File(context.filesDir, "recordings/rec-1.enc").absolutePath,
                durationMs = 5000L,
                sampleRate = 16000,
                fileSizeBytes = 1024L,
                createdAt = 1_700_000_000_000L
            )
        )
        database.documentDao().insertDocument(
            DocumentEntity(
                id = "doc-1",
                title = "System Design Notes",
                category = "system_design",
                format = "MD",
                path = File(context.filesDir, "documents/notes.md").absolutePath,
                status = "READY",
                createdAt = 1_700_000_000_000L
            )
        )
        database.skillDao().upsertSkill(
            SkillEntity(
                id = "clarity",
                category = "COMMUNICATION",
                name = "Clarity",
                level = 3.5,
                isProvisional = false,
                observationCount = 4,
                sessionCount = 3,
                spread = 0.5,
                trend = "IMPROVING",
                lastAssessedAt = 1_700_000_000_000L
            )
        )
        database.installedModelDao().upsertModel(
            InstalledModelEntity(
                id = "gemma-4-e2b-it-litertlm",
                role = "CHAT",
                runtime = "litertlm",
                displayName = "Gemma 4 E2B",
                fileName = "gemma-4-E2B-it.litertlm",
                path = "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm",
                sizeBytes = 2588147712L,
                sha256 = "abc",
                status = "INSTALLED",
                license = "Apache-2.0"
            )
        )

        val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
        val docFile = File(docsDir, "notes.md").apply { writeText("# Notes") }
        val packsDir = File(context.filesDir, "packs").apply { mkdirs() }
        val packFile = File(packsDir, "custom.json").apply { writeText("{}") }

        // 1. Export to ZIP
        val baos = ByteArrayOutputStream()
        val exportResult = personalDataManager.exportAllToZip(baos)
        assertTrue("Export failed: $exportResult", exportResult is DomainResult.Success)
        val summary = (exportResult as DomainResult.Success).data
        assertEquals(1, summary.sessionCount)
        assertEquals(1, summary.turnCount)
        assertEquals(1, summary.recordingCount)
        assertEquals(1, summary.documentCount)
        assertEquals(1, summary.skillCount)

        // Verify ZIP entries are readable and valid
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.containsKey("manifest.json"))
        assertTrue(entries.containsKey("profile.json"))
        assertTrue(entries.containsKey("sessions.json"))
        assertTrue(entries.containsKey("assessments.json"))
        assertTrue(entries.containsKey("speech.json"))
        assertTrue(entries.containsKey("learning.json"))
        assertTrue(entries.containsKey("knowledge.json"))
        assertTrue(entries.containsKey("audio/rec-1.wav"))

        val profileJson = JSONObject(entries["profile.json"]!!.toString(Charsets.UTF_8))
        assertEquals("Alex", profileJson.getJSONArray("user_profile").getJSONObject(0).getString("name"))
        assertEquals("RIFF_WAV_DATA", entries["audio/rec-1.wav"]!!.toString(Charsets.UTF_8))

        // 2. Delete everything
        val deleteResult = personalDataManager.deleteEverything()
        assertTrue("Delete failed: $deleteResult", deleteResult is DomainResult.Success)
        assertTrue(wipeCalled)
        assertFalse(docFile.exists())
        assertFalse(packFile.exists())
        assertFalse(docsDir.exists())
        assertFalse(packsDir.exists())

        // Verify all personal tables are empty
        assertNull(database.userProfileDao().getProfile())
        assertTrue(database.recordingDao().getAllRecordings().isEmpty())
        assertTrue(database.documentDao().observeAllDocuments().first().isEmpty())
        assertTrue(database.skillDao().getSkillsFlow().first().isEmpty())
        assertNull(database.sessionDao().getSession("sess-1"))
        assertNull(database.turnDao().getTurn("turn-1"))

        // Installed models remain intact
        assertNotNull(database.installedModelDao().getModel("gemma-4-e2b-it-litertlm"))
    }
}
