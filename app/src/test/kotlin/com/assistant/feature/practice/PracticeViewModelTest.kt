package com.assistant.feature.practice

import com.assistant.testing.testAppDispatchers
import com.assistant.testing.TestAudioKeySource
import org.junit.Assert.assertNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.flow.map
import com.assistant.domain.speech.live.LiveNudgeType
import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.domain.speech.VadActivity
import com.assistant.domain.common.DomainResult
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AsrResult
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingInfo
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.RecordingTarget
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.VadEngine
import com.assistant.domain.speech.metrics.FillerLexicon
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.engine.speech.audio.AudioStorageCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class PracticeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeRecorder: FakeAudioRecorder
    private lateinit var fakePlayer: FakeAudioPlayer
    private lateinit var fakeRepo: FakeUserProfileRepository
    private lateinit var fakeCipher: AudioStorageCipher
    private lateinit var fakeVad: FakeVadEngine
    private lateinit var fakeAsr: FakeAsrEngine
    private lateinit var fakeModelRepo: FakeModelRepository
    private lateinit var fakeRecRepo: FakeRecordingRepository
    private lateinit var fakeSpeechSettings: FakeSpeechSettingsRepository
    private lateinit var tempDir: File
    private lateinit var viewModel: PracticeViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        tempDir = File(System.getProperty("java.io.tmpdir"), "practice_test_${System.currentTimeMillis()}")
        tempDir.mkdirs()
        fakeCipher = AudioStorageCipher(TestAudioKeySource())
        fakeRecorder = FakeAudioRecorder(fakeCipher)
        fakePlayer = FakeAudioPlayer()
        fakeRepo = FakeUserProfileRepository()
        fakeVad = FakeVadEngine()
        fakeAsr = FakeAsrEngine()
        fakeModelRepo = FakeModelRepository()
        fakeRecRepo = FakeRecordingRepository()
        fakeSpeechSettings = FakeSpeechSettingsRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        tempDir.deleteRecursively()
    }

    private var fakeSessionRepo: SavingSessionRepository? = null
    private var fakeAligner: FakeAligner? = null
    private val engineEvents = mutableListOf<String>()

    /** Returns every word lower-cased, 100 ms later than the recogniser placed it. */
    private inner class FakeAligner : com.assistant.domain.speech.ForcedAlignmentEngine {
        override var isLoaded = false
        override suspend fun load(model: InstalledModel): com.assistant.domain.llm.LoadResult {
            engineEvents += "aligner.load"
            isLoaded = true
            return com.assistant.domain.llm.LoadResult.Success(model.id)
        }
        override suspend fun align(pcm: ShortArray, offsetMs: Long, transcript: String) =
            com.assistant.domain.speech.ForcedAlignment(
                words = fakeAsrWords.map { com.assistant.domain.speech.AlignedInterval(it.word.lowercase(), it.startMs + 100, it.endMs + 100) },
                phones = emptyList()
            )
        override suspend fun unload() { engineEvents += "aligner.unload"; isLoaded = false }
    }

    private val fakeAsrWords = listOf(
        AsrWord("Hello", 0L, 400L), AsrWord("world", 450L, 850L), AsrWord("this", 900L, 1200L),
        AsrWord("is", 1250L, 1450L), AsrWord("a", 1500L, 1600L), AsrWord("practice", 1650L, 2100L),
        AsrWord("test", 2150L, 2500L)
    )

    private class SavingSessionRepository : com.assistant.domain.session.SessionRepository {
        val saved = mutableListOf<com.assistant.domain.session.Session>()
        override fun getAllSessions() = kotlinx.coroutines.flow.flowOf(saved.toList())
        override fun getTurnsForSession(sessionId: String) =
            kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.session.Turn>())
        override suspend fun getSession(id: String) = saved.find { it.id == id }
        override suspend fun getTurn(id: String): com.assistant.domain.session.Turn? = null
        override suspend fun saveSession(session: com.assistant.domain.session.Session) { saved += session }
        override suspend fun saveTurn(turn: com.assistant.domain.session.Turn) = Unit
        override suspend fun deleteTurn(id: String) = Unit
        override suspend fun deleteSession(id: String) = Unit
        override suspend fun clearAll() = Unit
    }

    private fun createViewModel(
        applicationScope: kotlinx.coroutines.CoroutineScope? = null,
        learningRepository: com.assistant.domain.learning.LearningRepository? = null,
        storyRepository: com.assistant.domain.story.StoryRepository? = null,
        pendingAnalyses: com.assistant.speech.PendingAnalysisStore? = null,
        keepAlive: com.assistant.speech.RecordingKeepAlive? = null
    ) = PracticeViewModel(
        audioRecorder = fakeRecorder,
        audioPlayer = fakePlayer,
        profileRepository = fakeRepo,
        recordingsDir = tempDir,
        vadEngine = fakeVad,
        modelRepository = fakeModelRepo,
        recordingRepository = fakeRecRepo,
        speechSettingsRepository = fakeSpeechSettings,
        analysisPipeline = com.assistant.speech.SpeechAnalysisPipeline(
            fakeCipher, fakeVad, fakeAsr, fakeModelRepo, fakeRecRepo, fakeSpeechSettings, fakeAligner
        ),
        learningRepository = learningRepository,
        sessionRepository = fakeSessionRepo,
        applicationScope = applicationScope,
        dispatchers = testAppDispatchers(testDispatcher),
        storyRepository = storyRepository,
        pendingAnalyses = pendingAnalyses,
        keepAlive = keepAlive
    )

    @Test
    fun aLibraryTopicIsShownUntilAnotherExerciseIsChosen() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.selectExerciseById("explain_60s", topic = "Caching")
        assertEquals("Caching", viewModel.uiState.value.topic)

        viewModel.selectExercise(viewModel.uiState.value.exercises.first { it.id != "explain_60s" })
        assertEquals(null, viewModel.uiState.value.topic)
    }

    @Test
    fun aStoryTellingIsLockedToItsStoryAndItsAttemptIsLinked() = runTest(testDispatcher) {
        val stories = com.assistant.testing.InMemoryStoryRepository()
        stories.saveStory(com.assistant.domain.story.Story("s1", "Launch night", com.assistant.domain.story.StoryType.MOMENT, createdAt = 1, updatedAt = 1))
        val learning = com.assistant.testing.AttemptsLearningRepository()
        viewModel = createViewModel(learningRepository = learning, storyRepository = stories)
        advanceUntilIdle()

        viewModel.selectExerciseById("story_tell_moment", storyId = "s1")
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals("story_tell_moment", state.selectedExercise.id)
        assertEquals("Launch night", state.storyTitle)
        assertFalse("a telling cannot be switched to another exercise", state.canChangeExercise)

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()
        viewModel.analyzeRecording { }
        advanceUntilIdle()

        val attempt = learning.attempts.value.single()
        assertEquals("story_tell_moment", attempt.exerciseId)
        assertEquals("s1", attempt.storyId)
    }

    @Test
    fun focusModeIsOffByDefaultAndIsRememberedForTheUser() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.focusMode)

        viewModel.setFocusMode(true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.focusMode)
        assertTrue(com.assistant.domain.profile.ProfilePreferences.focusMode(fakeRepo.getProfile()!!.preferencesJson))

        // A new screen reads it back.
        val again = createViewModel()
        advanceUntilIdle()
        assertTrue(again.uiState.value.focusMode)
    }

    @Test
    fun stoppingShowsAsSavingUntilTheTakeIsStored() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.pauseRecording()
        advanceUntilIdle()
        assertEquals(com.assistant.ui.components.RecState.PAUSED, viewModel.uiState.value.recState)

        viewModel.stopRecording()
        assertEquals(com.assistant.ui.components.RecState.STOPPING, viewModel.uiState.value.recState)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isStopping)
        assertEquals(com.assistant.ui.components.RecState.STOPPED, viewModel.uiState.value.recState)
    }

    @Test
    fun anUnknownStoryLeavesOrdinaryPracticeThatCanChangeExercise() = runTest(testDispatcher) {
        viewModel = createViewModel(storyRepository = com.assistant.testing.InMemoryStoryRepository())
        advanceUntilIdle()

        viewModel.selectExerciseById("story_turn", storyId = "gone")
        advanceUntilIdle()

        assertEquals("story_turn", viewModel.uiState.value.selectedExercise.id)
        assertEquals(null, viewModel.uiState.value.storyId)
        assertTrue(viewModel.uiState.value.canChangeExercise)
    }

    @Test
    fun testInitialStateWithoutConsent() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(RecordingState.IDLE, state.recordingState)
        assertFalse(state.hasConsent)
        assertFalse(state.showConsentDialog)
        assertFalse(state.hasAudioPermission)
        assertEquals(0L, state.elapsedSeconds)
        assertEquals(PracticeExercise.BUILT_IN_EXERCISES.first(), state.selectedExercise)
    }

    @Test
    fun aBaselineTaskCanBeOpenedByIdEvenThoughItIsNotInTheExerciseList() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        val task = com.assistant.domain.baseline.BaselineTasks.ALL[2]
        viewModel.selectExerciseById(task.id)

        assertEquals(task.id, viewModel.uiState.value.selectedExercise.id)
        assertFalse(viewModel.uiState.value.exercises.any { it.id == task.id })
    }

    @Test
    fun aReadAloudCheckOpensByIdAndCannotBeSwapped() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        val reading = com.assistant.domain.lens.ReadAloudExercises.ALL.first()
        viewModel.selectExerciseById(reading.id)

        assertEquals(reading.text, viewModel.uiState.value.selectedExercise.prompt)
        assertFalse(viewModel.uiState.value.canChangeExercise)
        assertFalse(viewModel.uiState.value.exercises.any { it.id == reading.id })
    }

    @Test
    fun testRecordTappedWithoutConsentOpensDialog() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        var permissionRequested = false
        viewModel.onRecordTapped(onRequestPermission = { permissionRequested = true })

        val state = viewModel.uiState.value
        assertTrue("Consent dialog should be shown", state.showConsentDialog)
        assertFalse("Permission should not be requested before consent", permissionRequested)
        assertEquals(RecordingState.IDLE, state.recordingState)
    }

    @Test
    fun testGrantConsentUpdatesStateAndPersists() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        var permissionRequested = false
        viewModel.grantConsent(andStartRecording = true, onRequestPermission = { permissionRequested = true })
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.hasConsent)
        assertFalse(state.showConsentDialog)
        assertTrue("Permission should be requested after consent granted", permissionRequested)

        val profile = fakeRepo.getProfile()
        assertNotNull(profile)
        assertTrue(com.assistant.domain.profile.ProfilePreferences.hasRecordingConsent(profile!!.preferencesJson))
    }

    @Test
    fun testStartRecordingUpdatesStateAndStreamsAudio() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()

        viewModel.startRecording()
        advanceUntilIdle()

        assertEquals(RecordingState.RECORDING, viewModel.uiState.value.recordingState)
        assertNotNull(fakeRecorder.activeTarget)

        // Stream audio frames and verify level meter
        val samples = ShortArray(1600) { 8000 }
        fakeRecorder.frameFlow.emit(AudioFrame(samples = samples, sampleRate = 16000, timestampMs = 1500L))
        advanceUntilIdle()

        assertEquals(1L, viewModel.uiState.value.elapsedSeconds)
        val meter = viewModel.levelMeter.value
        assertTrue("RMS dBFS should be measured", meter.liveRmsDbfs > -100.0)
        assertTrue("Normalized level should be above 0", meter.normalizedLevel > 0.0f)
        assertEquals(1, meter.recentAmplitudes.size)
    }

    @Test
    fun meterKeepsOnlyTheNewestLevelsAndScreenStateChangesOncePerSecond() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        assertEquals(RecordingState.RECORDING, viewModel.uiState.value.recordingState)

        val screenStates = mutableListOf<PracticeUiState>()
        val watcher = backgroundScope.launch { viewModel.uiState.collect { screenStates += it } }
        advanceUntilIdle()
        screenStates.clear()

        // 40 frames of 100 ms: 4 seconds of audio.
        repeat(40) { i ->
            fakeRecorder.frameFlow.emit(AudioFrame(samples = ShortArray(1600) { 8000 }, sampleRate = 16000, timestampMs = (i + 1) * 100L))
            advanceUntilIdle()
        }
        watcher.cancel()

        assertEquals(LevelMeterState.METER_HISTORY, viewModel.levelMeter.value.recentAmplitudes.size)
        assertEquals(4L, viewModel.uiState.value.elapsedSeconds)
        assertEquals("one screen update per elapsed second", 4, screenStates.size)
    }

    @Test
    fun testPauseAndResumeFlow() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()

        viewModel.pauseRecording()
        advanceUntilIdle()
        assertEquals(RecordingState.PAUSED, viewModel.uiState.value.recordingState)
        assertTrue(fakeRecorder.isPaused)

        viewModel.resumeRecording()
        advanceUntilIdle()
        assertEquals(RecordingState.RECORDING, viewModel.uiState.value.recordingState)
        assertFalse(fakeRecorder.isPaused)
    }

    @Test
    fun testStopRecordingPreparesPlayback() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()

        viewModel.stopRecording()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(RecordingState.STOPPED, state.recordingState)
        assertTrue(fakeRecorder.isStopped)
        assertNotNull(state.lastRecordingUri)
        assertEquals(3000L, state.lastRecordingDurationMs)
        assertEquals(state.lastRecordingUri, fakePlayer.preparedUri)
    }

    @Test
    fun testPlaybackControls() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()

        viewModel.playAudio()
        advanceUntilIdle()
        assertTrue(fakePlayer.isPlaying)

        viewModel.pauseAudio()
        advanceUntilIdle()
        assertFalse(fakePlayer.isPlaying)

        viewModel.seekAudio(2500L)
        advanceUntilIdle()
        assertEquals(2500L, fakePlayer.seekPositionMs)

        viewModel.stopAudio()
        advanceUntilIdle()
        assertFalse(fakePlayer.isPlaying)
    }

    @Test
    fun testResetRecordingReleasesPlayerAndResetsState() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()

        viewModel.resetRecording()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(RecordingState.IDLE, state.recordingState)
        assertEquals(0L, state.elapsedSeconds)
        assertTrue(fakePlayer.isReleased)
    }

    @Test
    fun testAnalyzeRecordingCompletesAndNavigates() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()

        viewModel.stopRecording()
        advanceUntilIdle()

        var navigatedRecordingId: String? = null
        viewModel.analyzeRecording(onNavigateToAnalytics = { id -> navigatedRecordingId = id })
        advanceUntilIdle()

        assertNotNull("Must navigate to analytics with valid recording id", navigatedRecordingId)
        val state = viewModel.uiState.value
        assertFalse(state.isAnalyzing)
        assertEquals(navigatedRecordingId, state.analyzedRecordingId)
        // Every analysis step finished; word timing, without its model, was skipped (PLAN.md U2b).
        assertEquals(true, state.analysisStages?.isFinished)
        assertEquals(
            com.assistant.domain.common.StageStatus.SKIPPED,
            state.analysisStages?.statusOf(com.assistant.domain.common.ProcessingStage.TIMING_WORDS)
        )

        // Verify saved in repository
        val saved = fakeRecRepo.getRecording(navigatedRecordingId!!)
        assertNotNull(saved)
        val report = fakeRecRepo.getSpeechReport(navigatedRecordingId!!)
        assertNotNull(report)
        assertTrue((report?.pace?.value?.overallWpm ?: 0.0) >= 0.0)
    }

    private fun pendingStore() = com.assistant.speech.PendingAnalysisStore(tempDir, fakeRecRepo, testAppDispatchers(testDispatcher))

    private fun markers() = tempDir.listFiles()!!.filter { it.name.endsWith(com.assistant.speech.PendingAnalysisStore.MARKER_SUFFIX) }

    @Test
    fun anAnalysisMarksItselfPendingUntilItsReportIsSaved() = runTest(testDispatcher) {
        // While the analysis runs a marker is on disk (PLAN.md U2d); a saved report removes it.
        viewModel = createViewModel(pendingAnalyses = pendingStore())
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()

        viewModel.analyzeRecording { }
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.analyzedRecordingId)
        assertTrue("the marker is removed once the report is saved", markers().isEmpty())
    }

    @Test
    fun aTakeLeftByAKilledAnalysisReopensReadyToAnalyse() = runTest(testDispatcher) {
        // The app was killed during analysis: an earlier process left the audio and its marker.
        val audio = File(tempDir, "rec_killed.encwav").apply { writeBytes(ByteArray(32)) }
        pendingStore().markStarted(audio.path, com.assistant.domain.baseline.BaselineTasks.EXERCISES.first().id, null, 42_000L)

        viewModel = createViewModel(pendingAnalyses = pendingStore())
        advanceUntilIdle()
        viewModel.restoreInterruptedTake("rec_killed.encwav")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(RecordingState.STOPPED, state.recordingState)
        assertEquals(audio.absolutePath, state.lastRecordingUri)
        assertEquals(42_000L, state.lastRecordingDurationMs)
        assertEquals(com.assistant.domain.baseline.BaselineTasks.EXERCISES.first().id, state.selectedExercise.id)
    }

    @Test
    fun anUnknownTakeChangesNothing() = runTest(testDispatcher) {
        viewModel = createViewModel(pendingAnalyses = pendingStore())
        advanceUntilIdle()
        viewModel.restoreInterruptedTake("missing.encwav")
        advanceUntilIdle()

        assertEquals(RecordingState.IDLE, viewModel.uiState.value.recordingState)
    }

    private suspend fun kotlinx.coroutines.test.TestScope.stoppedTake() {
        viewModel = createViewModel(pendingAnalyses = pendingStore())
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()
    }

    /** Records what the recording notification would show and lets a test tap its buttons. */
    private class FakeKeepAlive : com.assistant.speech.RecordingKeepAlive {
        val taps = kotlinx.coroutines.flow.MutableSharedFlow<com.assistant.speech.RecordingCommand>(extraBufferCapacity = 4)
        override val commands: Flow<com.assistant.speech.RecordingCommand> = taps
        val events = mutableListOf<String>()
        override fun begin() { events += "begin" }
        override fun setPaused(paused: Boolean) { events += if (paused) "paused" else "resumed" }
        override fun end() { events += "end" }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.recordingWith(alive: FakeKeepAlive) {
        viewModel = createViewModel(keepAlive = alive)
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
    }

    @Test
    fun theNotificationLivesExactlyAsLongAsTheRecording() = runTest(testDispatcher) {
        val alive = FakeKeepAlive()
        recordingWith(alive)
        viewModel.pauseRecording(); advanceUntilIdle()
        viewModel.resumeRecording(); advanceUntilIdle()
        viewModel.stopRecording(); advanceUntilIdle()

        assertEquals(listOf("begin", "paused", "resumed", "end"), alive.events)
    }

    @Test
    fun theNotificationsPauseAndStopButtonsControlTheRecording() = runTest(testDispatcher) {
        val alive = FakeKeepAlive()
        recordingWith(alive)

        alive.taps.emit(com.assistant.speech.RecordingCommand.PAUSE); advanceUntilIdle()
        assertEquals(RecordingState.PAUSED, viewModel.uiState.value.recordingState)
        alive.taps.emit(com.assistant.speech.RecordingCommand.RESUME); advanceUntilIdle()
        assertEquals(RecordingState.RECORDING, viewModel.uiState.value.recordingState)
        alive.taps.emit(com.assistant.speech.RecordingCommand.STOP); advanceUntilIdle()
        assertEquals(RecordingState.STOPPED, viewModel.uiState.value.recordingState)
        assertEquals("end", alive.events.last())
    }

    @Test
    fun aStoppedTakeIsMarkedSoHomeOffersItIfItIsLeftBehind() = runTest(testDispatcher) {
        stoppedTake()
        val uri = viewModel.uiState.value.lastRecordingUri!!

        // The marker has no owning process, so the same app run offers it too.
        val offered = pendingStore().interrupted().single()
        assertEquals(File(uri).name, offered.audioFileName)
        assertTrue(offered.neverAnalysed)
    }

    @Test
    fun leavingWhileRecordingStopsAndKeepsTheTake() = runTest(testDispatcher) {
        // Not backgroundScope: advanceUntilIdle does not wait for background work.
        val appScope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob())
        viewModel = createViewModel(applicationScope = appScope, pendingAnalyses = pendingStore())
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()

        viewModel.leave()
        advanceUntilIdle()

        assertEquals(RecordingState.STOPPED, viewModel.uiState.value.recordingState)
        assertEquals(1, pendingStore().interrupted().size)
    }

    @Test
    fun anAnalysedTakeLeavesNoMarker() = runTest(testDispatcher) {
        stoppedTake()
        viewModel.analyzeRecording { }
        advanceUntilIdle()
        assertTrue(markers().isEmpty())
    }

    @Test
    fun recordAgainAsksFirstAndKeepingTheTakeChangesNothing() = runTest(testDispatcher) {
        stoppedTake()
        val uri = viewModel.uiState.value.lastRecordingUri!!

        viewModel.requestRetake()
        assertTrue(viewModel.uiState.value.confirmRetake)
        viewModel.cancelRetake()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.confirmRetake)
        assertEquals(RecordingState.STOPPED, state.recordingState)
        assertEquals(uri, state.lastRecordingUri)
        assertTrue(File(uri).exists())
    }

    @Test
    fun confirmingARetakeDeletesTheUnsavedTakeFile() = runTest(testDispatcher) {
        stoppedTake()
        val uri = viewModel.uiState.value.lastRecordingUri!!
        assertTrue(File(uri).exists())

        viewModel.requestRetake()
        viewModel.confirmRetake()
        advanceUntilIdle()

        assertEquals(RecordingState.IDLE, viewModel.uiState.value.recordingState)
        assertEquals(null, viewModel.uiState.value.lastRecordingUri)
        assertFalse("the discarded take must not stay on disk", File(uri).exists())
    }

    @Test
    fun aRetakeAfterAnalysisKeepsTheSavedRecordingsAudio() = runTest(testDispatcher) {
        stoppedTake()
        val uri = viewModel.uiState.value.lastRecordingUri!!
        viewModel.analyzeRecording { }
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.analyzedRecordingId)

        viewModel.confirmRetake()
        advanceUntilIdle()

        assertTrue("the analysed recording still owns its audio", File(uri).exists())
    }

    @Test
    fun aFailedAnalysisShowsWhichStepFailed() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()
        java.io.File(viewModel.uiState.value.lastRecordingUri!!).delete()

        var navigated = false
        viewModel.analyzeRecording { navigated = true }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(navigated)
        assertFalse(state.isAnalyzing)
        assertNotNull(state.errorMessage)
        assertEquals(com.assistant.domain.common.ProcessingStage.READING_AUDIO, state.analysisStages?.failedStage)
    }

    @Test
    fun analysisFinishesAfterTheScreenIsClosedButDoesNotNavigate() = runTest(testDispatcher) {
        val sessions = SavingSessionRepository()
        fakeSessionRepo = sessions
        viewModel = createViewModel(applicationScope = backgroundScope)
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()

        var navigated = false
        viewModel.analyzeRecording { navigated = true }
        // The user leaves Practice before the analysis has run (F18).
        androidx.lifecycle.ViewModelStore().apply { put("practice", viewModel) }.clear()
        advanceUntilIdle()

        assertEquals(1, fakeRecRepo.getAllRecordings().size)
        assertEquals(1, sessions.saved.size)
        assertFalse("no navigation from a closed screen", navigated)
    }

    @Test
    fun testAnalysisSavesACompletedPracticeSessionForTheRecording() = runTest(testDispatcher) {
        val sessions = SavingSessionRepository()
        fakeSessionRepo = sessions

        val recordingId = recordAndAnalyze()

        assertNotNull(recordingId)
        val session = sessions.saved.single()
        assertEquals(com.assistant.domain.practice.PracticeSessions.sessionIdFor(recordingId!!), session.id)
        assertEquals(com.assistant.domain.session.SessionType.PRACTICE, session.type)
        assertEquals(com.assistant.domain.session.SessionStatus.COMPLETED, session.status)
        assertEquals(session.id, fakeRecRepo.sessionIds[recordingId])
    }

    @Test
    fun withoutASpeechModelTheScreenWarnsBeforeRecording() = runTest(testDispatcher) {
        viewModel = createViewModel()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.speechModelMissing)

        fakeModelRepo.asrModels = listOf(whisper(ModelStatus.INSTALLED))
        viewModel = createViewModel()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.speechModelMissing)
    }

    private fun whisper(status: ModelStatus) = InstalledModel(
        id = "sherpa-onnx-whisper-base-en-int8", role = ModelRole.ASR, runtime = "sherpa-onnx",
        displayName = "Whisper Base English", fileName = "whisper-base.en", path = "/models/whisper-base.en",
        sizeBytes = 1L, sha256 = "", status = status, license = "MIT"
    )

    private suspend fun kotlinx.coroutines.test.TestScope.recordAndAnalyze(): String? {
        viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
        viewModel.stopRecording()
        advanceUntilIdle()
        var recordingId: String? = null
        viewModel.analyzeRecording(onNavigateToAnalytics = { id -> recordingId = id })
        advanceUntilIdle()
        return recordingId
    }

    @Test
    fun testAnalysisTranscribesWithTheInstalledSpeechModel() = runTest(testDispatcher) {
        val installed = whisper(ModelStatus.INSTALLED)
        fakeModelRepo.asrModels = listOf(installed)

        val recordingId = recordAndAnalyze()

        assertEquals(listOf(installed), fakeAsr.loadedModels)
        assertNotNull(recordingId)
    }

    @Test
    fun testAnalysisUsesTheSpeechTimingModelAfterUnloadingWhisper() = runTest(testDispatcher) {
        // P2.2 Task 4, decision 47: aligned times replace the estimates, and the two models
        // are never loaded together.
        fakeModelRepo.asrModels = listOf(whisper(ModelStatus.INSTALLED))
        fakeModelRepo.alignerModels = listOf(
            whisper(ModelStatus.INSTALLED).copy(id = "fa", role = ModelRole.ASR_ALIGNER, path = "/models/fa")
        )
        fakeAligner = FakeAligner()
        fakeAsr.onUnload = { engineEvents += "asr.unload" }

        val recordingId = recordAndAnalyze()

        assertEquals(listOf("asr.unload", "aligner.load", "aligner.unload"), engineEvents)
        val report = fakeRecRepo.getSpeechReport(recordingId!!)!!
        assertEquals(1.0, report.alignedWordShare!!, 1e-9)
        assertFalse(report.wordTimingEstimated)
        val words = fakeRecRepo.getTranscriptWords(recordingId)
        assertEquals(fakeAsrWords.map { it.startMs + 100 }, words.map { it.startMs })
        assertEquals("Hello", words.first().word) // the recogniser's text is kept
    }

    @Test
    fun testWithoutTheSpeechTimingModelTimingStaysEstimated() = runTest(testDispatcher) {
        fakeModelRepo.asrModels = listOf(whisper(ModelStatus.INSTALLED))
        fakeAligner = FakeAligner()

        val recordingId = recordAndAnalyze()

        val report = fakeRecRepo.getSpeechReport(recordingId!!)!!
        assertEquals(null, report.alignedWordShare)
        assertTrue(engineEvents.isEmpty())
    }

    @Test
    fun testAnalysisSkipsASpeechModelThatFailedItsInstallCheck() = runTest(testDispatcher) {
        fakeModelRepo.asrModels = listOf(whisper(ModelStatus.INCOMPATIBLE))

        val recordingId = recordAndAnalyze()

        assertTrue(fakeAsr.loadedModels.isEmpty())
        assertNotNull("Analysis still completes with acoustic metrics only", recordingId)
    }

    private class FakeAudioRecorder(private val cipher: AudioStorageCipher) : AudioRecorder {
        val frameFlow = MutableSharedFlow<AudioFrame>()
        var activeTarget: RecordingTarget? = null
        var isPaused = false
        var isStopped = false

        override fun start(target: RecordingTarget): Flow<AudioFrame> {
            activeTarget = target
            isPaused = false
            isStopped = false

            // Create encrypted WAV file on start
            val targetFile = File(target.outputUri)
            val writer = cipher.createEncryptedWriter(targetFile)
            val samples = ShortArray(16000 * 3) { 1000 }
            writer.writeChunk(samples)
            writer.close()

            return frameFlow
        }

        override suspend fun pause() {
            isPaused = true
        }

        override suspend fun resume() {
            isPaused = false
        }

        override suspend fun stop(): RecordingInfo {
            isStopped = true
            val targetUri = activeTarget?.outputUri ?: File(System.getProperty("java.io.tmpdir"), "fake_${System.currentTimeMillis()}.encwav").absolutePath
            val targetFile = File(targetUri)
            if (!targetFile.exists()) {
                targetFile.parentFile?.mkdirs()
                val writer = cipher.createEncryptedWriter(targetFile)
                writer.use { w: com.assistant.engine.speech.audio.EncryptedWavWriter ->
                    w.writeChunk(ShortArray(48000) { 1000 })
                }
            }
            return RecordingInfo(
                id = activeTarget?.id ?: "fake_id",
                durationMs = 3000L,
                sampleCount = 48000L,
                uri = targetFile.absolutePath
            )
        }
    }

    private class FakeUserProfileRepository : UserProfileRepository {
        private val state = MutableStateFlow<UserProfile?>(UserProfile(name = "Tester", goals = "Interview prep"))

        override fun getProfileFlow(): Flow<UserProfile?> = state

        override suspend fun getProfile(): UserProfile? = state.value

        override suspend fun saveProfile(profile: UserProfile) {
            state.value = profile
        }

        override suspend fun clearAll() {
            state.value = null
        }
    }

    private class FakeAudioPlayer : AudioPlayer {
        private val _state = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = _state.asStateFlow()

        var preparedUri: String? = null
        var isPlaying = false
        var isReleased = false
        var seekPositionMs: Long? = null

        override suspend fun prepare(sourceUri: String) {
            preparedUri = sourceUri
            _state.value = PlaybackState(
                status = PlaybackStatus.PAUSED,
                currentPositionMs = 0L,
                durationMs = 5000L
            )
        }

        override suspend fun play() {
            isPlaying = true
            _state.value = _state.value.copy(status = PlaybackStatus.PLAYING)
        }

        override suspend fun pause() {
            isPlaying = false
            _state.value = _state.value.copy(status = PlaybackStatus.PAUSED)
        }

        override suspend fun seekTo(positionMs: Long) {
            seekPositionMs = positionMs
            _state.value = _state.value.copy(currentPositionMs = positionMs)
        }

        override suspend fun stop() {
            isPlaying = false
            _state.value = _state.value.copy(status = PlaybackStatus.PAUSED, currentPositionMs = 0L)
        }

        override suspend fun release() {
            isReleased = true
            isPlaying = false
            _state.value = PlaybackState(status = PlaybackStatus.IDLE)
        }
    }

    // --- Live coach (P2.3) ---

    private fun vadModel() = InstalledModel(
        id = "silero-vad-v4", role = ModelRole.VAD, runtime = "sherpa-onnx", displayName = "Silero VAD",
        fileName = "silero_vad.onnx", path = "/x/silero_vad.onnx", sizeBytes = 1L, sha256 = "",
        status = ModelStatus.INSTALLED, license = "MIT"
    )

    /** Emits [seconds] of 100 ms chunks; a 150 Hz tone where [speechAt] is true, silence elsewhere. */
    private suspend fun emitChunks(seconds: Int, speechAt: (Long) -> Boolean) {
        var phase = 0.0
        for (i in 0 until seconds * 10) {
            val t = i * 100L
            val speaking = speechAt(t)
            val samples = ShortArray(1600) {
                phase += 2 * Math.PI * 150.0 / 16000
                if (speaking) (9000 * kotlin.math.sin(phase)).toInt().toShort() else 0
            }
            fakeRecorder.frameFlow.emit(AudioFrame(samples = samples, sampleRate = 16000, timestampMs = t))
        }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.startRecordingWithConsent() {
        viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.grantConsent()
        viewModel.updatePermissionStatus(isGranted = true)
        advanceUntilIdle()
        viewModel.startRecording()
        advanceUntilIdle()
    }

    @Test
    fun testLiveCoachShowsALongSilenceNudgeAndStoresItWithTheReport() = runTest(testDispatcher) {
        fakeModelRepo.vadModels = listOf(vadModel())
        val speech: (Long) -> Boolean = { it < 12_000 || it >= 17_000 }
        fakeVad.speechAt = speech
        startRecordingWithConsent()

        emitChunks(17, speech)
        advanceTimeBy(100)
        val shown = viewModel.uiState.value.activeNudge
        assertEquals(LiveNudgeType.LONG_SILENCE, shown?.type)

        // It leaves the screen after three seconds.
        advanceTimeBy(PracticeViewModel.NUDGE_VISIBLE_MS + 100)
        assertNull(viewModel.uiState.value.activeNudge)

        viewModel.stopRecording()
        advanceUntilIdle()
        var id: String? = null
        viewModel.analyzeRecording { id = it }
        advanceUntilIdle()
        assertEquals(listOf(shown), fakeRecRepo.reports[id!!]!!.liveNudges)
    }

    @Test
    fun testLiveCoachNeedsTheVadModel() = runTest(testDispatcher) {
        startRecordingWithConsent()
        emitChunks(20) { it < 12_000 }
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.liveCoachNeedsVadModel)
        assertNull(viewModel.uiState.value.activeNudge)
        assertEquals(0, fakeVad.activityCalls)
    }

    @Test
    fun testLiveCoachOffDoesNotRunTheVadWhileRecording() = runTest(testDispatcher) {
        fakeModelRepo.vadModels = listOf(vadModel())
        fakeSpeechSettings.level = LiveCoachLevel.OFF
        startRecordingWithConsent()
        emitChunks(20) { it < 12_000 }
        advanceUntilIdle()

        assertEquals(0, fakeVad.activityCalls)
        assertFalse(viewModel.uiState.value.liveCoachNeedsVadModel)
        assertNull(viewModel.uiState.value.activeNudge)
    }

    @Test
    fun testVibrationSettingReachesTheScreen() = runTest(testDispatcher) {
        fakeModelRepo.vadModels = listOf(vadModel())
        fakeSpeechSettings.vibration = true
        startRecordingWithConsent()
        assertTrue(viewModel.uiState.value.vibrateOnNudge)
    }

    private class FakeVadEngine : VadEngine {
        /** Live "speaking now" flag by chunk start time; speech everywhere unless set. */
        var speechAt: (Long) -> Boolean = { true }
        var activityCalls = 0

        override fun segments(pcm: Flow<AudioFrame>): Flow<SpeechSegment> = flow {
            emit(SpeechSegment(startMs = 0L, endMs = 2500L, isSpeech = true))
        }

        override fun activity(pcm: Flow<AudioFrame>): Flow<VadActivity> {
            activityCalls++
            return pcm.map { VadActivity(it, speechAt(it.timestampMs)) }
        }
    }

    private class FakeAsrEngine : AsrEngine {
        override val capabilities = AsrCapabilities(
            wordTimestamps = true,
            confidence = true,
            punctuation = true,
            keepsFillers = true
        )
        var isLoadedState = false
        val loadedModels = mutableListOf<InstalledModel>()

        override val isLoaded: Boolean get() = isLoadedState

        override suspend fun load(model: InstalledModel): com.assistant.domain.llm.LoadResult {
            loadedModels += model
            isLoadedState = true
            return com.assistant.domain.llm.LoadResult.Success(model.id)
        }

        override suspend fun transcribe(pcm: ShortArray, offsetMs: Long): AsrResult {
            return AsrResult(
                text = "Hello world this is a practice test",
                words = listOf(
                    AsrWord("Hello", 0L, 400L, 0.99f),
                    AsrWord("world", 450L, 850L, 0.98f),
                    AsrWord("this", 900L, 1200L, 0.97f),
                    AsrWord("is", 1250L, 1450L, 0.99f),
                    AsrWord("a", 1500L, 1600L, 0.99f),
                    AsrWord("practice", 1650L, 2100L, 0.98f),
                    AsrWord("test", 2150L, 2500L, 0.99f)
                )
            )
        }

        override suspend fun unload() {
            isLoadedState = false
            onUnload()
        }

        var onUnload: () -> Unit = {}
    }

    private class FakeModelRepository : ModelRepository {
        var asrModels: List<InstalledModel> = emptyList()
        var alignerModels: List<InstalledModel> = emptyList()
        var vadModels: List<InstalledModel> = emptyList()

        override fun getInstalledModels(): Flow<List<InstalledModel>> = flow { emit(emptyList()) }
        override suspend fun getInstalledModel(id: String): InstalledModel? = null
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> =
            when (role) {
                ModelRole.ASR -> asrModels
                ModelRole.ASR_ALIGNER -> alignerModels
                ModelRole.VAD -> vadModels
                else -> emptyList()
            }
        override fun getCatalog(): Flow<List<CatalogModel>> = flow { emit(emptyList()) }
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (bytesCopied: Long) -> Unit): DomainResult<InstalledModel> =
            DomainResult.Failure("Not implemented")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> =
            DomainResult.Failure("Not implemented")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0L, 0L, 0L)
    }

    private class FakeRecordingRepository : RecordingRepository {
        val items = mutableMapOf<String, RecordingItem>()
        val reports = mutableMapOf<String, SpeechReport>()
        val sessionIds = mutableMapOf<String, String?>()

        override suspend fun saveRecording(recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?): String {
            items[recording.id] = recording
            wordsById[recording.id] = words
            sessionIds[recording.id] = sessionId
            reports[recording.id] = report
            return "rep_${recording.id}"
        }

        override suspend fun getRecording(id: String): RecordingItem? = items[id]
        override fun observeAllRecordings(): Flow<List<RecordingItem>> = flow { emit(items.values.toList()) }
        override suspend fun getAllRecordings(): List<RecordingItem> = items.values.toList()
        val wordsById = mutableMapOf<String, List<AsrWord>>()
        override suspend fun getTranscriptWords(recordingId: String): List<AsrWord> = wordsById[recordingId] ?: emptyList()
        override suspend fun getSpeechReport(recordingId: String): SpeechReport? = reports[recordingId]
        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = flow { emit(reports[recordingId]) }
        override suspend fun deleteRecording(id: String) { items.remove(id) }
        override suspend fun deleteAllRecordings() { items.clear() }
        override suspend fun enforceRetentionPolicy(currentTimeMs: Long): Int = 0
    }

    private class FakeSpeechSettingsRepository : SpeechSettingsRepository {
        override val fillerLexicon: Flow<FillerLexicon> = flow { emit(FillerLexicon.DEFAULT) }
        override suspend fun getFillerLexicon(): FillerLexicon = FillerLexicon.DEFAULT
        override suspend fun addUnambiguousFiller(word: String) {}
        override suspend fun addContextDependentFiller(phrase: String) {}
        override suspend fun removeFiller(phrase: String) {}
        override suspend fun resetFillerLexicon() {}
        override val audioRetentionPolicy: Flow<AudioRetentionPolicy> = flow { emit(AudioRetentionPolicy.KEEP_FOREVER) }
        override suspend fun getAudioRetentionPolicy(): AudioRetentionPolicy = AudioRetentionPolicy.KEEP_FOREVER
        override suspend fun setAudioRetentionPolicy(policy: AudioRetentionPolicy) {}
        override val pauseThresholdMs: Flow<Long> = flow { emit(250L) }
        override suspend fun getPauseThresholdMs(): Long = 250L
        override suspend fun setPauseThresholdMs(ms: Long) {}
        override val extendedSilenceThresholdMs: Flow<Long> = flow { emit(2000L) }
        override suspend fun getExtendedSilenceThresholdMs(): Long = 2000L
        override suspend fun setExtendedSilenceThresholdMs(ms: Long) {}
        var level = LiveCoachLevel.GENTLE
        var vibration = false
        override val liveCoachLevel: Flow<LiveCoachLevel> get() = flow { emit(level) }
        override suspend fun getLiveCoachLevel(): LiveCoachLevel = level
        override suspend fun setLiveCoachLevel(level: LiveCoachLevel) { this.level = level }
        override val liveCoachVibration: Flow<Boolean> get() = flow { emit(vibration) }
        override suspend fun getLiveCoachVibration(): Boolean = vibration
        override suspend fun setLiveCoachVibration(enabled: Boolean) { vibration = enabled }
    }
}
