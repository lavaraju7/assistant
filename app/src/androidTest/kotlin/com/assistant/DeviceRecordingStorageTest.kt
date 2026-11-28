package com.assistant

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.speech.RecordingRepositoryImpl
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.feature.recordings.RecordingStorageContent
import com.assistant.feature.recordings.RecordingStorageUiState
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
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
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class DeviceRecordingStorageTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: RecordingRepository

    @Before
    fun setup() {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        val keyManager = DatabaseKeyManager(context)
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)

        database = androidx.room.Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "device_recording_test.db"
        )
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()

        repository = RecordingRepositoryImpl(
            context = context,
            recordingDao = database.recordingDao(),
            transcriptWordDao = database.transcriptWordDao(),
            speechReportDao = database.speechReportDao(),
            speechObservationDao = database.speechObservationDao()
        )
    }

    private fun saveScreenshot(name: String) {
        val rootNode = composeTestRule.onAllNodes(isRoot())[0]
        val bitmap: Bitmap = rootNode.captureToImage().asAndroidBitmap()

        try {
            val file = File(context.cacheDir, "$name.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } catch (_: Exception) {}
    }

    @Test
    fun testRenderRecordingStorageScreenEmptyState() {
        val state = RecordingStorageUiState(
            recordings = emptyList(),
            totalStorageBytes = 0L,
            isLoading = false
        )

        composeTestRule.setContent {
            RecordingStorageContent(
                uiState = state,
                onPlayRecording = {},
                onPausePlayback = {},
                onStopPlayback = {},
                onSeekTo = {},
                onDeleteRecording = {},
                onDeleteAllRecordings = {},
                onNavigateBack = {}
            )
        }

        composeTestRule.onNodeWithText("Recording Storage").assertIsDisplayed()
        composeTestRule.onNodeWithText("0 recordings stored").assertIsDisplayed()
        composeTestRule.onNodeWithText("No Recordings Found").assertIsDisplayed()

        saveScreenshot("m4_recordings_empty_state")
    }

    @Test
    fun testRenderRecordingStorageScreenWithItemsAndDialog() {
        val r1 = RecordingItem(
            id = "rec_01",
            filePath = "/data/local/tmp/rec_01.encwav",
            durationMs = 45000L,
            fileSizeBytes = 1440000L,
            createdAt = 1731900000000L
        )
        val r2 = RecordingItem(
            id = "rec_02",
            filePath = "/data/local/tmp/rec_02.encwav",
            durationMs = 62000L,
            fileSizeBytes = 1984000L,
            createdAt = 1731903600000L
        )

        val state = RecordingStorageUiState(
            recordings = listOf(r1, r2),
            totalStorageBytes = 3424000L,
            isLoading = false
        )

        composeTestRule.setContent {
            RecordingStorageContent(
                uiState = state,
                onPlayRecording = {},
                onPausePlayback = {},
                onStopPlayback = {},
                onSeekTo = {},
                onDeleteRecording = {},
                onDeleteAllRecordings = {},
                onNavigateBack = {}
            )
        }

        composeTestRule.onNodeWithText("2 recordings stored").assertIsDisplayed()
        composeTestRule.onAllNodesWithContentDescription("Delete recording")[0].performClick()

        composeTestRule.onNodeWithText("Delete Recording?").assertIsDisplayed()
        saveScreenshot("m4_recordings_list_screen")
    }

    @Test
    fun testDeviceRecordingDeletionAndCascadeCleanup() {
        runBlocking {
            val audioFile = File(context.cacheDir, "test_device_delete_target.encwav")
            audioFile.writeBytes(ByteArray(4096) { 0x7F })
            assertTrue(audioFile.exists())

            val words = listOf(
                AsrWord("Offline", 0L, 400L, 0.99f),
                AsrWord("assistant", 450L, 1100L, 0.97f)
            )
            val segments = listOf(
                SpeechSegment(0L, 1200L, isSpeech = true)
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
                id = "device_rec_to_delete",
                filePath = audioFile.absolutePath,
                durationMs = 2000L,
                sampleRate = 16000,
                fileSizeBytes = 4096L,
                createdAt = System.currentTimeMillis()
            )

            repository.saveRecording(item, words, report, "whisper-base-en")

            // Verify row exists and file exists
            assertNotNull(repository.getRecording("device_rec_to_delete"))
            assertEquals(2, repository.getTranscriptWords("device_rec_to_delete").size)
            assertNotNull(repository.getSpeechReport("device_rec_to_delete"))
            assertTrue(audioFile.exists())

            // Delete the recording
            repository.deleteRecording("device_rec_to_delete")

            // Verify file is removed and database rows are removed
            assertNull(repository.getRecording("device_rec_to_delete"))
            assertEquals(0, repository.getTranscriptWords("device_rec_to_delete").size)
            assertNull(repository.getSpeechReport("device_rec_to_delete"))
            assertFalse("Audio file must be completely deleted from disk", audioFile.exists())
        }
    }
}
