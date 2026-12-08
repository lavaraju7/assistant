package com.assistant.feature.replay

import com.assistant.testing.testAppDispatchers
import com.assistant.testing.TestAudioKeySource
import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.engine.speech.audio.AudioStorageCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/** P2.1 Task 6: replay paths that need no audio decryption (DR4, DR5). */
@OptIn(ExperimentalCoroutinesApi::class)
class ReplayViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val repo = FakeRecordingRepository()
    private val player = FakePlayer()

    @Before
    fun setup() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(id: String?) = ReplayViewModel(
        savedStateHandle = SavedStateHandle(if (id != null) mapOf("recordingId" to id) else emptyMap()),
        recordingRepository = repo,
        audioPlayer = player,
        audioCipher = AudioStorageCipher(TestAudioKeySource()),
        dispatchers = testAppDispatchers(testDispatcher)
    )

    private fun report(timestamps: Boolean): SpeechReport = SpeechMetricsCalculator.compute(
        pcm = ShortArray(16000 * 3),
        sampleRate = 16000,
        totalDurationMs = 3000L,
        segments = listOf(SpeechSegment(0L, 1200L, true), SpeechSegment(2000L, 3000L, true)),
        words = listOf(AsrWord("Hello", 0L, 500L), AsrWord("there", 2000L, 2500L)),
        capabilities = AsrCapabilities(wordTimestamps = timestamps, confidence = false, punctuation = true, keepsFillers = true)
    )

    @Test
    fun unknownRecordingIsReportedAsNotFound() = runTest(testDispatcher) {
        val vm = viewModel("missing")
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertEquals(ReplayProblem.NOT_FOUND, vm.uiState.value.problem)
        assertNull(vm.uiState.value.timeline)
    }

    @Test
    fun deletedAudioStillShowsTranscriptAndMarkersButCannotPlay() = runTest(testDispatcher) {
        // DR5: the retention policy deleted the audio (empty path).
        repo.saveRecording(RecordingItem("rec_1", "", 3000L), listOf(AsrWord("Hello", 0L, 500L), AsrWord("there", 2000L, 2500L)), report(false), "whisper")
        val vm = viewModel("rec_1")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(ReplayProblem.AUDIO_DELETED, state.problem)
        assertNotNull(state.timeline)
        assertEquals(listOf("Hello", "there"), state.timeline!!.words.map { it.text })
        assertTrue(state.timeline!!.wordTimingEstimated) // DR4: Whisper gives no timestamps
        assertFalse(state.canPlay)
        assertNull(state.envelope)

        vm.togglePlay()
        vm.seekTo(1_000)
        advanceUntilIdle()
        assertEquals(0, player.playCalls)
        assertEquals(0, player.seekCalls)
    }

    @Test
    fun aMissingFileOnDiskIsTreatedAsDeleted() = runTest(testDispatcher) {
        repo.saveRecording(RecordingItem("rec_2", "/no/such/file.encwav", 3000L), emptyList(), report(true), "zipformer")
        val vm = viewModel("rec_2")
        advanceUntilIdle()

        assertEquals(ReplayProblem.AUDIO_DELETED, vm.uiState.value.problem)
        assertFalse(vm.uiState.value.timeline!!.wordTimingEstimated)
    }

    private class FakePlayer : AudioPlayer {
        var playCalls = 0
        var seekCalls = 0
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        override suspend fun prepare(sourceUri: String) {}
        override suspend fun play() { playCalls++ }
        override suspend fun pause() {}
        override suspend fun seekTo(positionMs: Long) { seekCalls++ }
        override suspend fun stop() {}
        override suspend fun release() {}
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
