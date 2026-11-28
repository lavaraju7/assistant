package com.assistant.feature.analytics

import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechAnalyticsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeRepo: FakeRecordingRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeRecordingRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testLoadAnalyticsSuccessfully() = runTest(testDispatcher) {
        val words = listOf(
            AsrWord("Hello", 0L, 500L, 0.99f),
            AsrWord("world", 550L, 1000L, 0.98f)
        )
        val segments = listOf(SpeechSegment(0L, 1200L, isSpeech = true))
        val pcm = ShortArray(16000 * 2) { 0 }
        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = 2000L,
            segments = segments,
            words = words,
            capabilities = AsrCapabilities(wordTimestamps = true, confidence = true, punctuation = true, keepsFillers = true)
        )
        val item = RecordingItem("rec_123", "/path/123.encwav", 2000L)
        fakeRepo.saveRecording(item, words, report, "whisper-base-en")

        val viewModel = SpeechAnalyticsViewModel(
            savedStateHandle = SavedStateHandle(mapOf("recordingId" to "rec_123")),
            recordingRepository = fakeRepo
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertNotNull(state.recording)
        assertEquals("rec_123", state.recording?.id)
        assertNotNull(state.report)
        assertEquals(2, state.words.size)
    }

    @Test
    fun testLoadAnalyticsMissingIdSetsError() = runTest(testDispatcher) {
        val viewModel = SpeechAnalyticsViewModel(
            savedStateHandle = SavedStateHandle(),
            recordingRepository = fakeRepo
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.errorMessage)
        assertNull(state.report)
    }

    @Test
    fun testConfidenceDialogState() = runTest(testDispatcher) {
        val words = listOf(AsrWord("Test", 0L, 500L, 0.99f))
        val segments = listOf(SpeechSegment(0L, 800L, isSpeech = true))
        val pcm = ShortArray(16000) { 0 }
        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = 1000L,
            segments = segments,
            words = words,
            capabilities = AsrCapabilities(wordTimestamps = true, confidence = true, punctuation = true, keepsFillers = true)
        )
        fakeRepo.saveRecording(RecordingItem("rec_1", "/path.encwav", 1000L), words, report, "whisper")

        val viewModel = SpeechAnalyticsViewModel(
            savedStateHandle = SavedStateHandle(mapOf("recordingId" to "rec_1")),
            recordingRepository = fakeRepo
        )
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.selectedMetricConfidence)
        viewModel.showConfidenceDetails(report.pace)
        assertEquals(report.pace, viewModel.uiState.value.selectedMetricConfidence)

        viewModel.dismissConfidenceDetails()
        assertNull(viewModel.uiState.value.selectedMetricConfidence)
    }

    private class FakeRecordingRepository : RecordingRepository {
        val items = mutableMapOf<String, RecordingItem>()
        val wordsMap = mutableMapOf<String, List<AsrWord>>()
        val reports = mutableMapOf<String, SpeechReport>()

        override suspend fun saveRecording(recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?): String {
            items[recording.id] = recording
            wordsMap[recording.id] = words
            reports[recording.id] = report
            return "rep_${recording.id}"
        }

        override suspend fun getRecording(id: String): RecordingItem? = items[id]
        override fun observeAllRecordings(): Flow<List<RecordingItem>> = flow { emit(items.values.toList()) }
        override suspend fun getAllRecordings(): List<RecordingItem> = items.values.toList()
        override suspend fun getTranscriptWords(recordingId: String): List<AsrWord> = wordsMap[recordingId] ?: emptyList()
        override suspend fun getSpeechReport(recordingId: String): SpeechReport? = reports[recordingId]
        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = flow { emit(reports[recordingId]) }
        override suspend fun deleteRecording(id: String) { items.remove(id) }
        override suspend fun deleteAllRecordings() { items.clear() }
        override suspend fun enforceRetentionPolicy(currentTimeMs: Long): Int = 0
    }
}
