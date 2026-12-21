package com.assistant

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.speech.SpeechSettingsRepositoryFactory
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.feature.settings.SettingsContent
import com.assistant.feature.settings.SettingsUiState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class DeviceSpeechSettingsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    private lateinit var speechSettingsRepository: SpeechSettingsRepository
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        speechSettingsRepository = SpeechSettingsRepositoryFactory.create(context)
    }

    private fun saveScreenshot(name: String) {
        val rootNode = composeTestRule.onAllNodes(isRoot())[0]
        val bitmap: Bitmap = rootNode.captureToImage().asAndroidBitmap()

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
    fun testFillerLexiconPersistenceAndReset() {
        runBlocking {
            speechSettingsRepository.resetFillerLexicon()

            var lexicon = speechSettingsRepository.getFillerLexicon()
            assertTrue(lexicon.isUnambiguous("um"))
            assertTrue(lexicon.isUnambiguous("uh"))
            assertTrue(lexicon.isContextDependent("like"))
            assertTrue(lexicon.isContextDependent("you know"))

            speechSettingsRepository.addUnambiguousFiller("erm")
            speechSettingsRepository.addContextDependentFiller("right")
            speechSettingsRepository.addUnambiguousFiller("like") // Promote to unambiguous
            speechSettingsRepository.removeFiller("uh")

            lexicon = speechSettingsRepository.getFillerLexicon()
            assertTrue(lexicon.isUnambiguous("erm"))
            assertTrue(lexicon.isContextDependent("right"))
            assertTrue(lexicon.isUnambiguous("like"))
            assertFalse(lexicon.isContextDependent("like"))
            assertFalse(lexicon.isUnambiguous("uh"))

            // Reset back to defaults
            speechSettingsRepository.resetFillerLexicon()
            val resetLexicon = speechSettingsRepository.getFillerLexicon()
            assertTrue(resetLexicon.isUnambiguous("um"))
            assertTrue(resetLexicon.isUnambiguous("uh"))
            assertTrue(resetLexicon.isContextDependent("like"))
            assertFalse(resetLexicon.isUnambiguous("erm"))
        }
    }

    @Test
    fun testAudioRetentionPolicyPersistence() {
        runBlocking {
            speechSettingsRepository.setAudioRetentionPolicy(AudioRetentionPolicy.KEEP_FOREVER)
            assertEquals(AudioRetentionPolicy.KEEP_FOREVER, speechSettingsRepository.getAudioRetentionPolicy())

            speechSettingsRepository.setAudioRetentionPolicy(AudioRetentionPolicy.THIRTY_DAYS)
            assertEquals(AudioRetentionPolicy.THIRTY_DAYS, speechSettingsRepository.getAudioRetentionPolicy())

            speechSettingsRepository.setAudioRetentionPolicy(AudioRetentionPolicy.DELETE_AFTER_ANALYSIS)
            assertEquals(AudioRetentionPolicy.DELETE_AFTER_ANALYSIS, speechSettingsRepository.getAudioRetentionPolicy())

            // Restore default
            speechSettingsRepository.setAudioRetentionPolicy(AudioRetentionPolicy.KEEP_FOREVER)
            assertEquals(AudioRetentionPolicy.KEEP_FOREVER, speechSettingsRepository.getAudioRetentionPolicy())
        }
    }

    @Test
    fun testRenderSettingsScreenSpeechSection() {
        val testState = SettingsUiState(
            name = "Test User",
            goals = "Speaking Practice",
            audioRetentionPolicy = AudioRetentionPolicy.KEEP_FOREVER
        )

        composeTestRule.setContent {
            SettingsContent(
                uiState = testState,
                onNameChanged = {},
                onGoalsChanged = {},
                onTemperatureChanged = {},
                onContextLengthChanged = {},
                onSetAudioRetentionPolicy = {},
                onAddUnambiguousFiller = {},
                onAddContextDependentFiller = {},
                onRemoveFiller = {},
                onResetFillerLexicon = {},
                onSaveProfile = {},
                onResetAllData = {},
                onNavigateBack = {},
                onNavigateToModels = {}
            )
        }

        composeTestRule.onNodeWithText("Speaking preferences")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Audio File Retention")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Filler Words Lexicon")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("um")
            .performScrollTo()
            .assertIsDisplayed()

        saveScreenshot("m4_settings_speech_section")

        composeTestRule.onNodeWithText("Add Filler")
            .performScrollTo()
            .performClick()

        composeTestRule.onNodeWithText("Add Filler Word or Phrase")
            .assertIsDisplayed()

        saveScreenshot("m4_settings_add_filler_dialog")
    }
}
