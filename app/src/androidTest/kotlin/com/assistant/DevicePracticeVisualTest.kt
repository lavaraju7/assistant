package com.assistant

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.feature.practice.LevelMeterState
import com.assistant.feature.practice.PracticeContent
import com.assistant.feature.practice.PracticeUiState
import com.assistant.feature.practice.RecordingState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class DevicePracticeVisualTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun saveScreenshot(name: String, rootIndex: Int = 0) {
        val roots = composeTestRule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        val node = if (count > 1 && rootIndex < count) {
            roots[rootIndex]
        } else {
            roots[0]
        }
        val bitmap: Bitmap = node.captureToImage().asAndroidBitmap()

        try {
            val tmpDir = File("/data/local/tmp/screenshots")
            if (!tmpDir.exists()) tmpDir.mkdirs()
            val tmpFile = File(tmpDir, "$name.png")
            FileOutputStream(tmpFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } catch (_: Exception) {}

        try {
            val file = File(context.cacheDir, "$name.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } catch (_: Exception) {}
    }

    @Test
    fun testRenderPracticeConsentDialog() {
        val state = PracticeUiState(
            showConsentDialog = true,
            hasConsent = false
        )

        composeTestRule.setContent {
            MaterialTheme {
                PracticeContent(
                    uiState = state,
                    onNavigateBack = {},
                    onRecord = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onReset = {},
                    onSelectExercise = {},
                    onConsent = {},
                    onDismissConsent = {},
                    onGrantPermission = {},
                    onOpenSettings = {},
                    onDismissError = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Audio & Voice Privacy").assertIsDisplayed()
        composeTestRule.onNodeWithText("I Consent").assertIsDisplayed()

        saveScreenshot("m4_practice_consent_dialog", rootIndex = 1)
    }

    @Test
    fun testRenderPracticeScreenIdleReady() {
        val state = PracticeUiState(
            recordingState = RecordingState.IDLE,
            hasConsent = true,
            hasAudioPermission = true,
            selectedExercise = PracticeExercise.BUILT_IN_EXERCISES.first()
        )

        composeTestRule.setContent {
            MaterialTheme {
                PracticeContent(
                    uiState = state,
                    onNavigateBack = {},
                    onRecord = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onReset = {},
                    onSelectExercise = {},
                    onConsent = {},
                    onDismissConsent = {},
                    onGrantPermission = {},
                    onOpenSettings = {},
                    onDismissError = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Ready").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Start recording").assertIsDisplayed()
        // The exercise title is an overline, written in capitals.
        composeTestRule.onNodeWithText("EXPLAIN A CONCEPT IN 60 SECONDS").assertIsDisplayed()

        saveScreenshot("m4_practice_idle_screen")
    }

    @Test
    fun testRenderPracticeScreenRecordingWithLiveMeter() {
        val simulatedAmplitudes = listOf(
            0.15f, 0.22f, 0.35f, 0.48f, 0.65f, 0.72f, 0.85f, 0.60f, 0.45f, 0.30f,
            0.20f, 0.18f, 0.25f, 0.40f, 0.55f, 0.70f, 0.82f, 0.90f, 0.75f, 0.50f,
            0.35f, 0.22f, 0.15f, 0.30f, 0.55f, 0.68f, 0.74f, 0.62f, 0.40f, 0.28f
        )

        val state = PracticeUiState(
            recordingState = RecordingState.RECORDING,
            hasConsent = true,
            hasAudioPermission = true,
            elapsedSeconds = 25L,
            selectedExercise = PracticeExercise.BUILT_IN_EXERCISES.first()
        )

        composeTestRule.setContent {
            MaterialTheme {
                PracticeContent(
                    uiState = state,
                    levelMeter = { LevelMeterState(liveRmsDbfs = -18.5, normalizedLevel = 0.69f, recentAmplitudes = simulatedAmplitudes) },
                    onNavigateBack = {},
                    onRecord = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onReset = {},
                    onSelectExercise = {},
                    onConsent = {},
                    onDismissConsent = {},
                    onGrantPermission = {},
                    onOpenSettings = {},
                    onDismissError = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Recording").assertIsDisplayed()
        composeTestRule.onNodeWithText("00:25 / 01:00").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Stop and save").assertIsDisplayed()

        saveScreenshot("m4_practice_recording_screen")
    }

    @Test
    fun testRenderPracticeScreenPaused() {
        val state = PracticeUiState(
            recordingState = RecordingState.PAUSED,
            hasConsent = true,
            hasAudioPermission = true,
            elapsedSeconds = 25L,
            selectedExercise = PracticeExercise.BUILT_IN_EXERCISES.first()
        )

        composeTestRule.setContent {
            MaterialTheme {
                PracticeContent(
                    uiState = state,
                    levelMeter = { LevelMeterState(liveRmsDbfs = -32.0, normalizedLevel = 0.46f) },
                    onNavigateBack = {},
                    onRecord = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onReset = {},
                    onSelectExercise = {},
                    onConsent = {},
                    onDismissConsent = {},
                    onGrantPermission = {},
                    onOpenSettings = {},
                    onDismissError = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithText("Paused, not recording").onFirst().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Resume recording").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Stop and save").assertIsDisplayed()

        saveScreenshot("m4_practice_paused_screen")
    }

    @Test
    fun testRenderPracticeScreenStoppedSummary() {
        val state = PracticeUiState(
            recordingState = RecordingState.STOPPED,
            hasConsent = true,
            hasAudioPermission = true,
            elapsedSeconds = 45L,
            lastRecordingDurationMs = 45000L,
            selectedExercise = PracticeExercise.BUILT_IN_EXERCISES.first(),
            playbackState = PlaybackState(
                status = PlaybackStatus.PAUSED,
                currentPositionMs = 12000L,
                durationMs = 45000L
            )
        )

        composeTestRule.setContent {
            MaterialTheme {
                PracticeContent(
                    uiState = state,
                    onNavigateBack = {},
                    onRecord = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onReset = {},
                    onSelectExercise = {},
                    onConsent = {},
                    onDismissConsent = {},
                    onGrantPermission = {},
                    onOpenSettings = {},
                    onDismissError = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("45 seconds recorded • Encrypted at rest").assertIsDisplayed()
        composeTestRule.onNodeWithText("Record Again").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Recording Playback").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Play").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Stop").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("00:12").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("00:45").performScrollTo().assertIsDisplayed()

        saveScreenshot("m4_practice_stopped_screen")
    }
}
