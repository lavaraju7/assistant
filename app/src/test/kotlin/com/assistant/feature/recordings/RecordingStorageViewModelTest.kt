package com.assistant.feature.recordings

import com.assistant.testing.testAppDispatchers
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecordingStorageViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var fakeRepo: FakeRecordingRepository
    private lateinit var fakePlayer: FakeAudioPlayer
    private lateinit var viewModel: RecordingStorageViewModel
    private val assessed = com.assistant.testing.AssessedRecordings()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeRecordingRepository()
        fakePlayer = FakeAudioPlayer()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialStateLoadsRecordingsAndTotalSize() = testScope.runTest {
        val r1 = RecordingItem("r1", "/path/1.encwav", 10000L, fileSizeBytes = 2000L)
        val r2 = RecordingItem("r2", "/path/2.encwav", 20000L, fileSizeBytes = 4000L)
        fakeRepo.setRecordings(listOf(r1, r2))

        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.recordings.size)
        assertEquals(6000L, state.totalStorageBytes)
    }

    @Test
    fun theRetentionFiguresFollowTheChoiceAndTheRecordings() = testScope.runTest {
        val settings = com.assistant.testing.FakeSpeechSettingsRepository()
        fakeRepo.setRecordings(listOf(
            RecordingItem("r1", "/1", 1000L, fileSizeBytes = 2000L, retentionDeadline = 5_000L),
            RecordingItem("r2", "/2", 1000L, fileSizeBytes = 4000L, retentionDeadline = 9_000L)
        ))
        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed, null, settings)
        advanceUntilIdle()

        val kept = viewModel.uiState.value.retention!!
        assertEquals(com.assistant.domain.speech.AudioRetentionPolicy.KEEP_FOREVER, kept.policy)
        assertEquals(6000L, kept.totalBytes)
        assertEquals(2, kept.expiringCount)
        assertEquals(5_000L, kept.nextDeletionAtMs)

        settings.audioRetentionPolicy.value = com.assistant.domain.speech.AudioRetentionPolicy.THIRTY_DAYS
        advanceUntilIdle()
        assertEquals(com.assistant.domain.speech.AudioRetentionPolicy.THIRTY_DAYS, viewModel.uiState.value.retention!!.policy)
    }

    @Test
    fun withoutASettingsSourceThereAreNoRetentionFigures() = testScope.runTest {
        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed)
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.retention)
    }

    @Test
    fun eachRecordingSaysWhetherItHasAiFeedback() = testScope.runTest {
        // r2's evaluation failed, which stores nothing: it is offered again (PLAN.md U2c).
        fakeRepo.setRecordings(listOf(RecordingItem("r1", "/1", 1000L), RecordingItem("r2", "/2", 1000L)))
        assessed.ids.value = setOf("r1")

        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed)
        advanceUntilIdle()

        assertEquals(setOf("r1"), viewModel.uiState.value.recordingsWithFeedback)
        assessed.ids.value = setOf("r1", "r2")
        advanceUntilIdle()
        assertEquals(setOf("r1", "r2"), viewModel.uiState.value.recordingsWithFeedback)
    }

    @Test
    fun deleteAllAlsoRemovesTakesThatNeverBecameARecording() = testScope.runTest {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "storage_test_${System.nanoTime()}").apply { mkdirs() }
        val orphan = java.io.File(dir, "orphan.encwav").apply { writeBytes(ByteArray(4)) }
        val store = com.assistant.speech.PendingAnalysisStore(dir, fakeRepo, testAppDispatchers(testDispatcher))
        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed, store)
        advanceUntilIdle()

        viewModel.deleteAllRecordings()
        advanceUntilIdle()

        assertEquals(false, orphan.exists())
        dir.deleteRecursively()
    }

    @Test
    fun testPlayAndStopRecording() = testScope.runTest {
        val r1 = RecordingItem("r1", "/path/1.encwav", 10000L, fileSizeBytes = 2000L)
        fakeRepo.setRecordings(listOf(r1))

        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed)
        advanceUntilIdle()

        viewModel.playRecording(r1)
        advanceUntilIdle()

        assertEquals("r1", viewModel.uiState.value.currentlyPlayingId)
        assertEquals("/path/1.encwav", fakePlayer.preparedSource)
        assertEquals(PlaybackStatus.PLAYING, fakePlayer.state.value.status)

        viewModel.stopPlayback()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.currentlyPlayingId)
        assertEquals(PlaybackStatus.IDLE, fakePlayer.state.value.status)
    }

    @Test
    fun testDeleteRecordingStopsPlaybackIfActive() = testScope.runTest {
        val r1 = RecordingItem("r1", "/path/1.encwav", 10000L, fileSizeBytes = 2000L)
        val r2 = RecordingItem("r2", "/path/2.encwav", 20000L, fileSizeBytes = 4000L)
        fakeRepo.setRecordings(listOf(r1, r2))

        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed)
        advanceUntilIdle()

        viewModel.playRecording(r1)
        advanceUntilIdle()
        assertEquals("r1", viewModel.uiState.value.currentlyPlayingId)

        viewModel.deleteRecording("r1")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.currentlyPlayingId)
        assertEquals(1, viewModel.uiState.value.recordings.size)
        assertEquals(4000L, viewModel.uiState.value.totalStorageBytes)
    }

    @Test
    fun testDeleteAllRecordings() = testScope.runTest {
        val r1 = RecordingItem("r1", "/path/1.encwav", 10000L, fileSizeBytes = 2000L)
        val r2 = RecordingItem("r2", "/path/2.encwav", 20000L, fileSizeBytes = 4000L)
        fakeRepo.setRecordings(listOf(r1, r2))

        viewModel = RecordingStorageViewModel(fakeRepo, fakePlayer, testAppDispatchers(testDispatcher), assessed)
        advanceUntilIdle()

        viewModel.deleteAllRecordings()
        advanceUntilIdle()

        assertEquals(0, viewModel.uiState.value.recordings.size)
        assertEquals(0L, viewModel.uiState.value.totalStorageBytes)
    }

    private class FakeRecordingRepository : RecordingRepository {
        private val listFlow = MutableStateFlow<List<RecordingItem>>(emptyList())

        fun setRecordings(items: List<RecordingItem>) {
            listFlow.value = items
        }

        override suspend fun saveRecording(
            recording: RecordingItem,
            words: List<AsrWord>,
            report: SpeechReport,
            asrModelId: String,
            sessionId: String?
        ): String {
            listFlow.value = listFlow.value + recording
            return "report_id"
        }

        override suspend fun getRecording(id: String): RecordingItem? =
            listFlow.value.find { it.id == id }

        override fun observeAllRecordings(): Flow<List<RecordingItem>> = listFlow

        override suspend fun getAllRecordings(): List<RecordingItem> = listFlow.value

        override suspend fun getTranscriptWords(recordingId: String): List<AsrWord> = emptyList()

        override suspend fun getSpeechReport(recordingId: String): SpeechReport? = null

        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = MutableStateFlow(null)

        override suspend fun deleteRecording(id: String) {
            listFlow.value = listFlow.value.filterNot { it.id == id }
        }

        override suspend fun deleteAllRecordings() {
            listFlow.value = emptyList()
        }

        override suspend fun enforceRetentionPolicy(currentTimeMs: Long): Int = 0
    }

    private class FakeAudioPlayer : AudioPlayer {
        private val _state = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = _state.asStateFlow()
        var preparedSource: String? = null

        override suspend fun prepare(sourceUri: String) {
            preparedSource = sourceUri
            _state.value = PlaybackState(status = PlaybackStatus.IDLE, durationMs = 10000L)
        }

        override suspend fun play() {
            _state.value = _state.value.copy(status = PlaybackStatus.PLAYING)
        }

        override suspend fun pause() {
            _state.value = _state.value.copy(status = PlaybackStatus.PAUSED)
        }

        override suspend fun seekTo(positionMs: Long) {
            _state.value = _state.value.copy(currentPositionMs = positionMs)
        }

        override suspend fun stop() {
            _state.value = PlaybackState(status = PlaybackStatus.IDLE)
        }

        override suspend fun release() {
            _state.value = PlaybackState(status = PlaybackStatus.IDLE)
        }
    }
}
