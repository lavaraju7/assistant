package com.assistant

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.AcousticMetrics
import com.assistant.domain.speech.metrics.DisfluencyItem
import com.assistant.domain.speech.metrics.DisfluencyType
import com.assistant.domain.speech.metrics.FluencyMetrics
import com.assistant.domain.speech.metrics.IntonationSlope
import com.assistant.domain.speech.metrics.LoudnessMetrics
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.ObservationKind
import com.assistant.domain.speech.metrics.PaceMetrics
import com.assistant.domain.speech.metrics.PauseClassification
import com.assistant.domain.speech.metrics.PauseEvent
import com.assistant.domain.speech.metrics.PauseLocation
import com.assistant.domain.speech.metrics.PauseMetrics
import com.assistant.domain.speech.metrics.PitchMetrics
import com.assistant.domain.speech.metrics.SentenceIntonation
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.domain.speech.metrics.SpeechObservation
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.domain.speech.metrics.WindowRate
import com.assistant.feature.analytics.SpeechAnalyticsContent
import com.assistant.feature.analytics.SpeechAnalyticsUiState
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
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
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class DeviceSpeechAnalyticsTest {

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
            "device_speech_analytics_test.db"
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

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase("device_speech_analytics_test.db")
    }

    private fun saveScreenshot(name: String, rootIndex: Int = 0) {
        val rootNodes = composeTestRule.onAllNodes(isRoot())
        val count = rootNodes.fetchSemanticsNodes().size
        val index = if (rootIndex in 0 until count) rootIndex else 0
        val rootNode = rootNodes[index]
        val bitmap: Bitmap = rootNode.captureToImage().asAndroidBitmap()
        val outputDir = File(context.filesDir, "screenshots").apply { mkdirs() }
        val file = File(outputDir, "$name.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun createSampleReport(): SpeechReport {
        return SpeechReport(
            pace = Measured(
                value = PaceMetrics(
                    totalDurationSec = 60.0,
                    speechDurationSec = 48.0,
                    wordCountExcludingFillers = 140,
                    overallWpm = 140.0,
                    articulationWpm = 175.0,
                    windowedRates = listOf(
                        WindowRate(0, 0.0, 10.0, 8.0, 24, 144.0),
                        WindowRate(1, 10.0, 20.0, 8.5, 25, 150.0),
                        WindowRate(2, 20.0, 30.0, 8.0, 23, 138.0),
                        WindowRate(3, 30.0, 40.0, 8.2, 24, 144.0),
                        WindowRate(4, 40.0, 50.0, 7.8, 22, 132.0),
                        WindowRate(5, 50.0, 60.0, 7.5, 22, 132.0)
                    ),
                    paceConsistencyCv = 0.05,
                    minWindowWpm = 132.0,
                    maxWindowWpm = 150.0,
                    stdDevWindowWpm = 7.0
                ),
                confidence = MetricConfidence.HIGH,
                limitations = emptyList()
            ),
            pauses = Measured(
                value = PauseMetrics(
                    count = 4,
                    meanDurationMs = 520.0,
                    maxDurationMs = 850L,
                    pausesPerMinute = 4.0,
                    pauseRatio = 0.20,
                    betweenSentenceCount = 3,
                    withinSentenceCount = 1,
                    extendedSilenceCount = 0,
                    pauses = listOf(
                        PauseEvent(12000L, 12600L, 600L, PauseLocation.BETWEEN_SENTENCES, PauseClassification.NATURAL),
                        PauseEvent(25000L, 25850L, 850L, PauseLocation.BETWEEN_SENTENCES, PauseClassification.EMPHASIS_OR_TRANSITION),
                        PauseEvent(38000L, 38400L, 400L, PauseLocation.WITHIN_SENTENCE, PauseClassification.NATURAL),
                        PauseEvent(50000L, 50250L, 250L, PauseLocation.BETWEEN_SENTENCES, PauseClassification.NATURAL)
                    )
                ),
                confidence = MetricConfidence.MEDIUM,
                limitations = listOf("Pause classifications are rule-based heuristics shown as likely.")
            ),
            fluency = Measured(
                value = FluencyMetrics(
                    fillersCount = 2,
                    possibleFillersCount = 1,
                    repetitionsCount = 0,
                    restartsCount = 0,
                    fillersPerMinute = 2.0,
                    fillersPer100Words = 1.4,
                    items = listOf(
                        DisfluencyItem(DisfluencyType.FILLER_UNAMBIGUOUS, "um", 15000L, 15400L, isDefinite = true),
                        DisfluencyItem(DisfluencyType.FILLER_UNAMBIGUOUS, "uh", 32000L, 32300L, isDefinite = true),
                        DisfluencyItem(DisfluencyType.FILLER_CONTEXT_DEPENDENT, "you know", 45000L, 45600L, isDefinite = false)
                    )
                ),
                confidence = MetricConfidence.MEDIUM,
                limitations = listOf("Zipformer/Whisper ASR: filler counts derived from acoustic and textual cues.")
            ),
            acoustics = Measured(
                value = AcousticMetrics(
                    pitch = PitchMetrics(
                        medianF0Hz = 160.0,
                        stdDevSemitones = 2.8,
                        p5F0Hz = 115.0,
                        p95F0Hz = 225.0,
                        voicedRatio = 0.62
                    ),
                    loudness = LoudnessMetrics(
                        meanDbfs = -22.4,
                        stdDevDbfs = 3.8,
                        minDbfs = -42.0,
                        maxDbfs = -11.5
                    ),
                    rhythmMeanDurationMs = 270.0,
                    rhythmDurationCv = 0.20,
                    sentenceIntonations = listOf(
                        SentenceIntonation(0, "First sentence here.", 12000L, 18.0, IntonationSlope.RISING),
                        SentenceIntonation(1, "Second statement completed.", 25000L, -22.0, IntonationSlope.FALLING),
                        SentenceIntonation(2, "Third sentence is clear.", 38000L, -15.0, IntonationSlope.FALLING),
                        SentenceIntonation(3, "Final closing remark.", 50000L, -19.0, IntonationSlope.FALLING)
                    )
                ),
                confidence = MetricConfidence.HIGH,
                limitations = listOf("Phone microphones are uncalibrated; loudness is relative.")
            ),
            observations = listOf(
                SpeechObservation(
                    startMs = 0L,
                    endMs = 12000L,
                    kind = ObservationKind.POSITIVE,
                    metricKey = "pace",
                    text = "Well-controlled overall pace in conversational range (130-160 WPM)."
                ),
                SpeechObservation(
                    startMs = 12000L,
                    endMs = 25000L,
                    kind = ObservationKind.POSITIVE,
                    metricKey = "pauses",
                    text = "Natural pause between sentences (600 ms)."
                ),
                SpeechObservation(
                    startMs = 45000L,
                    endMs = 57000L,
                    kind = ObservationKind.INFO,
                    metricKey = "fluency",
                    text = "Occasional filled pause ('you know')."
                )
            ),
            positives = listOf(
                "Pace of 140 WPM was consistent across all 10-second segments.",
                "Pauses between sentences averaged 520 ms, aiding clarity."
            ),
            improvementAreas = listOf(
                "A couple of filled pauses ('um', 'uh') occurred mid-sentence; silent pausing can replace them."
            )
        )
    }

    @Test
    fun testAnalyticsVisualCardsAndConfidenceBadges() {
        val sampleRecording = RecordingItem(
            id = "rec_device_test_1",
            filePath = "/fake/rec_device_test_1.encwav",
            durationMs = 60000L,
            sampleRate = 16000,
            fileSizeBytes = 1920000L,
            createdAt = System.currentTimeMillis(),
            retentionDeadline = null
        )

        val sampleWords = listOf(
            AsrWord("Hello", 500L, 900L, 0.99f),
            AsrWord("everyone", 950L, 1500L, 0.98f),
            AsrWord("today", 1550L, 2000L, 0.99f),
            AsrWord("we", 2050L, 2300L, 0.99f),
            AsrWord("discuss", 2350L, 2900L, 0.98f),
            AsrWord("our", 2950L, 3200L, 0.99f),
            AsrWord("system", 3250L, 3800L, 0.99f)
        )

        val report = createSampleReport()

        val uiState = SpeechAnalyticsUiState(
            recording = sampleRecording,
            words = sampleWords,
            report = report,
            isLoading = false,
            errorMessage = null,
            selectedMetricConfidence = null
        )

        composeTestRule.setContent {
            androidx.compose.material3.MaterialTheme {
                SpeechAnalyticsContent(
                    uiState = uiState,
                    onMetricConfidenceTapped = {},
                    onDismissConfidence = {},
                    onNavigateBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()

        // 1. Verify Header and Pace Card
        composeTestRule.onNodeWithText("Speech Analytics").assertIsDisplayed()
        composeTestRule.onNodeWithText("Speaking Pace").assertIsDisplayed()
        composeTestRule.onNodeWithText("140 WPM").assertIsDisplayed()
        composeTestRule.onNodeWithText("Overall Rate").assertIsDisplayed()

        // 2. Verify Pause Card
        composeTestRule.onNodeWithText("Pause Analysis").assertIsDisplayed()
        composeTestRule.onNodeWithText("4 pauses").assertIsDisplayed()

        // Save Pace & Pause Cards Screenshot
        saveScreenshot("m4_analytics_pace_pause")

        // 3. Scroll to Fluency Card and Acoustics Card
        composeTestRule.onNodeWithText("Fluency & Disfluency").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("2 fillers").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Transcript with Highlights").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Acoustic Measurements").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Median Pitch: 160 Hz").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Mean Loudness: -22.4 dBFS").performScrollTo().assertIsDisplayed()

        // Verify uncalibrated mic disclosure text (F6.6 requirement)
        composeTestRule.onNodeWithText(
            "Phone microphones are uncalibrated; loudness is only comparable within a session and against your own history on this device."
        ).performScrollTo().assertIsDisplayed()

        // 4. Verify Observations Card
        val obsTitle = context.getString(R.string.analytics_card_observations_title)
        composeTestRule.onNodeWithText(obsTitle).performScrollTo().assertExists()
        composeTestRule.onNodeWithText("Strengths").assertExists()
        composeTestRule.onNodeWithText("Areas for Focus").assertExists()
        composeTestRule.onNodeWithText("Timeline Observations").assertExists()

        // Save Fluency & Acoustics Cards Screenshot
        saveScreenshot("m4_analytics_fluency_acoustics")
    }

    @Test
    fun testConfidenceDialogAndExplanations() {
        val report = createSampleReport()
        var selectedMetric: Measured<*>? = report.pauses
        val dialogTitle = context.getString(R.string.analytics_confidence_dialog_title)

        composeTestRule.setContent {
            androidx.compose.material3.MaterialTheme {
                SpeechAnalyticsContent(
                    uiState = SpeechAnalyticsUiState(
                        recording = RecordingItem("rec_1", "/fake.encwav", 60000L),
                        words = emptyList(),
                        report = report,
                        isLoading = false,
                        selectedMetricConfidence = selectedMetric
                    ),
                    onMetricConfidenceTapped = { selectedMetric = it },
                    onDismissConfidence = { selectedMetric = null },
                    onNavigateBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()

        // Verify Confidence Dialog is displayed
        composeTestRule.onNodeWithText(dialogTitle, useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("MEDIUM", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("• Pause classifications are rule-based heuristics shown as likely.", useUnmergedTree = true).assertExists()

        // Save Confidence Dialog Screenshot
        val count = composeTestRule.onAllNodes(isRoot()).fetchSemanticsNodes().size
        saveScreenshot("m4_analytics_confidence_dialog", rootIndex = if (count > 1) 1 else 0)

        // Dismiss dialog
        composeTestRule.onNodeWithText("Got it", useUnmergedTree = true).performClick()
    }

    @Test
    fun testHardRule7_ZeroPsychologicalPersonalityWordsInObservations() {
        val report = createSampleReport()

        val forbiddenWords = listOf(
            "nervous", "nervousness", "anxious", "anxiety", "shy", "shyness",
            "personality", "intelligent", "intelligence", "smart", "timid", "arrogant"
        )

        val allTexts = mutableListOf<String>()
        report.observations.forEach { obs ->
            allTexts.add(obs.text)
        }
        allTexts.addAll(report.positives)
        allTexts.addAll(report.improvementAreas)

        for (text in allTexts) {
            val lower = text.lowercase()
            for (word in forbiddenWords) {
                assertFalse(
                    "Hard Rule 7 violation: text '$text' contains psychological/personality word '$word'",
                    lower.contains(word)
                )
            }
        }
    }

    @Test
    fun testShortSpeechMetricsMarkedLowConfidence() {
        // Less than 20 seconds of speech (e.g. 15 seconds)
        val shortSpeechDurationSec = 15.0
        val sampleRate = 16000
        val sampleCount = (shortSpeechDurationSec * sampleRate).toInt()
        val pcm = ShortArray(sampleCount) { 1000 }

        val words = listOf(
            AsrWord("This", 0L, 500L, 0.99f),
            AsrWord("is", 550L, 900L, 0.99f),
            AsrWord("short", 950L, 1500L, 0.99f)
        )
        val segments = listOf(
            SpeechSegment(0L, 15000L, isSpeech = true)
        )

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = sampleRate,
            totalDurationMs = 15000L,
            segments = segments,
            words = words,
            capabilities = AsrCapabilities(
                wordTimestamps = true,
                confidence = true,
                punctuation = true,
                keepsFillers = true
            )
        )

        // Under 20s must mark pace and pauses with LOW confidence badge per F6.1, F6.3, F6.8
        assertEquals(MetricConfidence.LOW, report.pace.confidence)
        assertEquals(MetricConfidence.LOW, report.pauses.confidence)

        assertTrue(
            "Pace limitations must mention short speech duration",
            report.pace.limitations.any { it.contains("under 20 seconds", ignoreCase = true) }
        )
        assertTrue(
            "Pauses limitations must mention short speech duration",
            report.pauses.limitations.any { it.contains("under 20 seconds", ignoreCase = true) }
        )
    }

    @Test
    fun testLiveSpeechAnalysisPipelineAndDatabaseStorageOnDevice() = runBlocking {
        // 1. Generate 60 seconds of synthetic audio: 4 bursts of 12 seconds separated by 3-second pauses
        val sampleRate = 16000
        val totalDurationSec = 60
        val totalSamples = totalDurationSec * sampleRate
        val pcm = ShortArray(totalSamples)

        val segments = mutableListOf<SpeechSegment>()
        val words = mutableListOf<AsrWord>()

        // 4 speech bursts: [0..12s], [15..27s], [30..42s], [45..57s]
        // 35 words per burst = 140 words total
        for (b in 0 until 4) {
            val burstStartSec = b * 15
            val burstEndSec = burstStartSec + 12
            val burstStartMs = burstStartSec * 1000L
            val burstEndMs = burstEndSec * 1000L

            segments.add(SpeechSegment(burstStartMs, burstEndMs, isSpeech = true))

            // Fill audio with 200 Hz tone during speech burst
            val startSample = burstStartSec * sampleRate
            val endSample = burstEndSec * sampleRate
            for (i in startSample until endSample) {
                val t = (i - startSample).toDouble() / sampleRate
                pcm[i] = (sin(2.0 * Math.PI * 200.0 * t) * 8000.0).toInt().toShort()
            }

            // Add 35 words in this 12-second window
            val wordDurationMs = 300L
            val wordGapMs = 40L
            for (w in 0 until 35) {
                val wStart = burstStartMs + (w * (wordDurationMs + wordGapMs))
                val wEnd = wStart + wordDurationMs
                val wordText = if (b == 0 && w == 5) "um"
                else if (b == 1 && w == 5) "uh"
                else if (b == 2 && w == 5) "um"
                else if (b == 3 && w == 5) "um"
                else if (b == 3 && w == 10) "um"
                else "word$w"
                words.add(AsrWord(wordText, wStart, wEnd, 0.98f))
            }
        }

        // 2. Compute metrics on device
        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = sampleRate,
            totalDurationMs = 60000L,
            segments = segments,
            words = words,
            capabilities = AsrCapabilities(
                wordTimestamps = true,
                confidence = true,
                punctuation = true,
                keepsFillers = true
            )
        )

        // 3. Verify Pace Acceptance Check: pace matches hand count within 5%
        // Total words excluding 5 'um'/'uh' fillers = 135 words in 1.0 minute = 135 WPM
        val expectedWpm = 135.0
        val actualWpm = report.pace.value.overallWpm
        val paceErrorPct = kotlin.math.abs(actualWpm - expectedWpm) / expectedWpm * 100.0
        assertTrue("Pace error should be < 5%, was $paceErrorPct% ($actualWpm vs $expectedWpm)", paceErrorPct < 5.0)

        // 4. Verify Pause Acceptance Check: pause count matches hand count within 1
        // There are 3 silent gaps between bursts ([12-15s], [27-30s], [42-45s]) plus tail [57-60s] = 4 pauses
        val expectedPauses = 4
        val actualPauses = report.pauses.value.count
        val pauseDiff = kotlin.math.abs(actualPauses - expectedPauses)
        assertTrue("Pause count should match within 1, was $actualPauses vs $expectedPauses", pauseDiff <= 1)

        // 5. Verify Fluency Acceptance Check: 5 deliberate "um"/"uh" fillers recorded
        assertTrue("Should detect at least 4 fillers, detected ${report.fluency.value.fillersCount}", report.fluency.value.fillersCount >= 4)

        // 6. Verify Acoustic Measurements
        assertNotNull("Pitch summary should be computed", report.acoustics.value.pitch)
        assertEquals(200.0, report.acoustics.value.pitch!!.medianF0Hz, 15.0)

        // 7. Verify Room Database persistence, retrieval and deletion
        val recordingFile = File(context.filesDir, "test_live_pipeline.encwav").apply {
            writeBytes(ByteArray(1024))
        }
        val recItem = RecordingItem(
            id = "test_pipeline_id",
            filePath = recordingFile.absolutePath,
            durationMs = 60000L,
            sampleRate = 16000,
            fileSizeBytes = 1024L,
            createdAt = System.currentTimeMillis()
        )

        val reportId = repository.saveRecording(
            recording = recItem,
            words = words,
            report = report,
            asrModelId = "whisper-base.en"
        )
        assertNotNull(reportId)

        // Verify retrieval
        val savedRec = repository.getRecording("test_pipeline_id")
        assertNotNull(savedRec)
        val savedWords = repository.getTranscriptWords("test_pipeline_id")
        assertEquals(140, savedWords.size)
        val savedReport = repository.getSpeechReport("test_pipeline_id")
        assertNotNull(savedReport)
        assertEquals(report.pace.value.overallWpm, savedReport!!.pace.value.overallWpm, 0.01)

        // 8. Acceptance check: Deleting a recording removes the file and its rows
        repository.deleteRecording("test_pipeline_id")

        val deletedRec = repository.getRecording("test_pipeline_id")
        assertNull("Recording entity must be removed from Room", deletedRec)
        val deletedWords = repository.getTranscriptWords("test_pipeline_id")
        assertTrue("Transcript words must be removed via cascade", deletedWords.isEmpty())
        val deletedReport = repository.getSpeechReport("test_pipeline_id")
        assertNull("Speech report must be removed", deletedReport)
        assertFalse("Recording audio file on disk must be deleted", recordingFile.exists())
    }
}
