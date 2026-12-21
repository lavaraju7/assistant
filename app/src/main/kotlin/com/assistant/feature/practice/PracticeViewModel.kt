package com.assistant.feature.practice

import com.assistant.speech.RecordingCommand
import com.assistant.speech.RecordingKeepAlive
import com.assistant.speech.PendingAnalysisStore
import com.assistant.domain.common.ProcessingProgress
import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.speech.live.InputLevel
import com.assistant.domain.common.AppDispatchers
import kotlinx.coroutines.CancellationException
import com.assistant.domain.profile.ProfilePreferences
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.delay
import com.assistant.domain.speech.live.SyllableRateEstimator
import com.assistant.domain.speech.live.LiveNudge
import com.assistant.domain.speech.live.LiveCoachSession
import com.assistant.domain.speech.live.LiveCoachLevel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.lens.ReadAloudExercises
import com.assistant.domain.story.StoryExercises
import com.assistant.domain.story.StoryRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.speech.AsrChunk
import com.assistant.domain.speech.AsrChunkPlanner
import com.assistant.domain.speech.TranscriptAligner
import com.assistant.domain.speech.AsrResult
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.RecordingTarget
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.VadEngine
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.speech.SpeechAnalysisPipeline
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import com.assistant.di.AppModule
import javax.inject.Named

enum class RecordingState {
    IDLE,
    RECORDING,
    PAUSED,
    STOPPED,
    ERROR
}

data class PracticeUiState(
    val exercises: List<PracticeExercise> = PracticeExercise.BUILT_IN_EXERCISES,
    val selectedExercise: PracticeExercise = PracticeExercise.BUILT_IN_EXERCISES.first(),
    val recordingState: RecordingState = RecordingState.IDLE,
    val hasConsent: Boolean = false,
    /** No speech recognition model: a recording gets sound measures but no transcript (UX audit 3.2). */
    val speechModelMissing: Boolean = false,
    val showConsentDialog: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val showPermissionRationale: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val lastRecordingUri: String? = null,
    val lastRecordingDurationMs: Long = 0L,
    val playbackState: PlaybackState = PlaybackState(),
    val isAnalyzing: Boolean = false,
    /** The speech analysis steps (PLAN.md U2b); kept after a failure to show which step failed. */
    val analysisStages: ProcessingProgress? = null,
    val analyzedRecordingId: String? = null,
    val errorMessage: UiText? = null,
    /** The live nudge on screen now (P2.3), cleared after [PracticeViewModel.NUDGE_VISIBLE_MS]. */
    val activeNudge: LiveNudge? = null,
    /** Whether the screen should vibrate when a nudge appears (decision 51). */
    val vibrateOnNudge: Boolean = false,
    /** True while recording when the live coach is wanted but no VAD model is installed. */
    val liveCoachNeedsVadModel: Boolean = false,
    /** The story-bank story being told (P3.2), saved with the attempt; null for ordinary practice. */
    val storyId: String? = null,
    /** A library section being explained; shown above the prompt only. */
    val topic: String? = null,
    /** That story's title, shown above the prompt. */
    val storyTitle: String? = null,
    /** "Record again" was tapped with a take on hand: ask before throwing it away (PLAN.md U2e-1). */
    val confirmRetake: Boolean = false,
    /** Focus mode (DESIGN-SPEC.md 6.3): no side panel and no nudges on screen. Remembered per user. */
    val focusMode: Boolean = false,
    /** Stop was tapped and the take is being saved. */
    val isStopping: Boolean = false
) {
    /** The design-system recording state; null after an error, when no recording is under way. */
    val recState: com.assistant.ui.components.RecState?
        get() = recStateOf(recordingState, isStopping)

    /** A baseline task, a story telling or a read-aloud check is fixed: changing it would break its link. */
    val canChangeExercise: Boolean
        get() = storyId == null && !com.assistant.domain.baseline.BaselineTasks.isBaselineId(selectedExercise.id) &&
            !ReadAloudExercises.isReadAloudId(selectedExercise.id) &&
            (recordingState == RecordingState.IDLE || recordingState == RecordingState.STOPPED)
}

/**
 * The live input level, updated once per audio frame. Kept out of [PracticeUiState] so only the
 * meter redraws at frame rate, not the whole Practice screen (PRAGMA_FINDINGS O7).
 */
data class LevelMeterState(
    val liveRmsDbfs: Double = SILENT_DBFS,
    val normalizedLevel: Float = 0.0f,
    /** The newest [METER_HISTORY] levels, oldest first. */
    val recentAmplitudes: List<Float> = emptyList()
) {
    companion object {
        const val SILENT_DBFS = InputLevel.SILENT_DBFS
        const val METER_HISTORY = 30
    }
}

/**
 * How a [RecordingState] is shown (DESIGN-SPEC.md 6.3): saving shows as stopping whatever the state
 * before it; an error has no recording state of its own.
 */
fun recStateOf(state: RecordingState, isStopping: Boolean): com.assistant.ui.components.RecState? = when {
    isStopping && (state == RecordingState.RECORDING || state == RecordingState.PAUSED) -> com.assistant.ui.components.RecState.STOPPING
    state == RecordingState.IDLE -> com.assistant.ui.components.RecState.READY
    state == RecordingState.RECORDING -> com.assistant.ui.components.RecState.RECORDING
    state == RecordingState.PAUSED -> com.assistant.ui.components.RecState.PAUSED
    state == RecordingState.STOPPED -> com.assistant.ui.components.RecState.STOPPED
    else -> null
}

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val audioRecorder: AudioRecorder,
    private val audioPlayer: AudioPlayer,
    private val profileRepository: UserProfileRepository,
    @Named("recordingsDir") private val recordingsDir: File,
    private val vadEngine: VadEngine,
    private val modelRepository: ModelRepository,
    private val recordingRepository: RecordingRepository,
    private val speechSettingsRepository: SpeechSettingsRepository,
    /** Injected so tests can see it (S10). */
    private val analysisPipeline: SpeechAnalysisPipeline,
    private val learningRepository: LearningRepository? = null,
    private val sessionRepository: SessionRepository? = null,
    /**
     * App-wide scope for the analysis, so leaving the screen does not cancel it half-done (F18).
     * Null in tests that do not need it: the analysis then runs in [viewModelScope].
     */
    @Named(AppModule.APPLICATION_SCOPE) private val applicationScope: CoroutineScope? = null,
    private val dispatchers: AppDispatchers,
    private val storyRepository: StoryRepository? = null,
    /** Marks analyses in progress so one cut short by the app being killed is offered again (U2d). */
    private val pendingAnalyses: PendingAnalysisStore? = null,
    /** Keeps the microphone while the app is out of sight; its notification can pause and stop (U2e-3). */
    private val keepAlive: RecordingKeepAlive? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    private val _levelMeter = MutableStateFlow(LevelMeterState())
    /** Frame-rate meter state, separate from [uiState] on purpose (O7). */
    val levelMeter: StateFlow<LevelMeterState> = _levelMeter.asStateFlow()
    /** Ring of the newest levels; only touched on the collecting (main) coroutine. */
    private val amplitudeHistory = ArrayDeque<Float>(LevelMeterState.METER_HISTORY)


    private var recordingJob: Job? = null
    /** Set on the main thread when the screen is gone; read there before navigating. */
    private var isCleared = false
    private var nudgeClearJob: Job? = null
    private var liveCoach: LiveCoachSession? = null
    /** Nudges shown during the last recording, stored with its report (LC7). */
    private var recordedNudges: List<LiveNudge> = emptyList()

    init {
        loadConsentStatus()
        observePlaybackState()
        checkSpeechModel()
        observeNotificationCommands()
    }

    private fun observeNotificationCommands() {
        val alive = keepAlive ?: return
        viewModelScope.launch {
            alive.commands.collect { command ->
                when (command) {
                    RecordingCommand.PAUSE -> pauseRecording()
                    RecordingCommand.RESUME -> resumeRecording()
                    RecordingCommand.STOP -> stopRecording()
                }
            }
        }
    }

    private fun checkSpeechModel() {
        viewModelScope.launch {
            val installed = modelRepository.getInstalledModelsByRole(ModelRole.ASR).any { it.status == ModelStatus.INSTALLED }
            _uiState.update { it.copy(speechModelMissing = !installed) }
        }
    }

    private fun loadConsentStatus() {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            val hasConsent = profile != null && ProfilePreferences.hasRecordingConsent(profile.preferencesJson)
            val focusMode = profile != null && ProfilePreferences.focusMode(profile.preferencesJson)
            _uiState.update { it.copy(hasConsent = hasConsent, focusMode = focusMode) }
        }
    }

    private fun observePlaybackState() {
        viewModelScope.launch {
            audioPlayer.state.collect { pState ->
                _uiState.update { it.copy(playbackState = pState) }
            }
        }
    }

    fun selectExercise(exercise: PracticeExercise) {
        if (_uiState.value.recordingState == RecordingState.IDLE || _uiState.value.recordingState == RecordingState.STOPPED) {
            _uiState.update { it.copy(selectedExercise = exercise, topic = null) }
        }
    }

    /**
     * Opens [exerciseId]; with [storyId] the recording becomes a telling of that story (P3.2). The
     * baseline tasks (P3.1), the story tellings and the read-aloud checks (P3.3) run through this
     * screen but are not in the exercise list. An unknown story id is ignored, so the recording is ordinary practice.
     */
    fun selectExerciseById(exerciseId: String, storyId: String? = null, topic: String? = null) {
        val match = (_uiState.value.exercises + com.assistant.domain.baseline.BaselineTasks.EXERCISES + StoryExercises.TELLINGS +
            ReadAloudExercises.ALL.map { it.asExercise() })
            .find { it.id == exerciseId }
        if (match == null || !(_uiState.value.recordingState == RecordingState.IDLE || _uiState.value.recordingState == RecordingState.STOPPED)) return
        _uiState.update { it.copy(selectedExercise = match, storyId = null, storyTitle = null, topic = topic?.takeIf(String::isNotBlank)) }
        if (storyId.isNullOrBlank()) return
        viewModelScope.launch {
            val story = storyRepository?.getStory(storyId) ?: return@launch
            _uiState.update { it.copy(storyId = story.id, storyTitle = story.title) }
        }
    }

    fun onRecordTapped(onRequestPermission: () -> Unit) {
        val state = _uiState.value
        if (!state.hasConsent) {
            _uiState.update { it.copy(showConsentDialog = true) }
            return
        }
        if (!state.hasAudioPermission) {
            onRequestPermission()
            return
        }
        startRecording()
    }

    fun grantConsent(andStartRecording: Boolean = false, onRequestPermission: () -> Unit = {}) {
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(
                    preferencesJson = ProfilePreferences.withRecordingConsent(current.preferencesJson, true),
                    updatedAt = System.currentTimeMillis()
                )
            }
            _uiState.update { it.copy(hasConsent = true, showConsentDialog = false) }

            if (andStartRecording) {
                if (!_uiState.value.hasAudioPermission) {
                    onRequestPermission()
                } else {
                    startRecording()
                }
            }
        }
    }

    /** Turns focus mode on or off and remembers the choice for this user. */
    fun setFocusMode(on: Boolean) {
        _uiState.update { it.copy(focusMode = on) }
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(
                    preferencesJson = ProfilePreferences.withFocusMode(current.preferencesJson, on),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    fun dismissConsent() {
        _uiState.update { it.copy(showConsentDialog = false) }
    }

    fun updatePermissionStatus(isGranted: Boolean) {
        _uiState.update {
            it.copy(
                hasAudioPermission = isGranted,
                showPermissionRationale = !isGranted && it.hasConsent
            )
        }
    }

    fun dismissPermissionRationale() {
        _uiState.update { it.copy(showPermissionRationale = false) }
    }

    fun startRecording() {
        if (_uiState.value.recordingState == RecordingState.RECORDING) return
        if (!_uiState.value.hasConsent) {
            _uiState.update { it.copy(showConsentDialog = true) }
            return
        }
        if (!_uiState.value.hasAudioPermission) {
            _uiState.update { it.copy(showPermissionRationale = true) }
            return
        }

        viewModelScope.launch {
            audioPlayer.release()
        }

        if (!recordingsDir.exists()) {
            recordingsDir.mkdirs()
        }

        val recordingFile = File(recordingsDir, "rec_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.encwav")
        val target = RecordingTarget(
            id = UUID.randomUUID().toString(),
            outputUri = recordingFile.absolutePath
        )

        recordingJob?.cancel()

        _uiState.update {
            it.copy(
                recordingState = RecordingState.RECORDING,
                elapsedSeconds = 0L,
                analyzedRecordingId = null,
                analysisStages = null,
                isAnalyzing = false,
                errorMessage = null
            )
        }
        resetLevelMeter(keepHistory = false)
        keepAlive?.begin()

        recordedNudges = emptyList()
        recordingJob = viewModelScope.launch {
            try {
                val coach = prepareLiveCoach().also { liveCoach = it }
                val frames = audioRecorder.start(target)
                // Live coach (P2.3): frames also go through the VAD and the pure coach on the work
                // dispatcher; the encrypted file is written by the recorder as before.
                val stream = if (coach == null) {
                    frames.map { it to null }
                } else {
                    vadEngine.activity(frames)
                        .map { act -> act.frame to coach.accept(act.frame.samples, act.frame.timestampMs, act.isSpeech) }
                        .flowOn(dispatchers.default)
                }
                // The level is computed on the work dispatcher, not per frame on the main thread (O7).
                stream.map { (frame, nudge) -> LevelFrame(frame.timestampMs, nudge, InputLevel.dbfs(frame.samples)) }
                    .flowOn(dispatchers.default)
                    .collect { (timestampMs, nudge, dbfs) ->
                    nudge?.let(::showNudge)
                    val normalized = InputLevel.meterPosition(dbfs)
                    val elapsedSec = timestampMs / 1000L

                    if (amplitudeHistory.size == LevelMeterState.METER_HISTORY) amplitudeHistory.removeFirst()
                    amplitudeHistory.addLast(normalized)
                    _levelMeter.value = LevelMeterState(dbfs, normalized, amplitudeHistory.toList())
                    // The screen state changes only when the elapsed second does, not per frame.
                    if (_uiState.value.elapsedSeconds != elapsedSec) {
                        _uiState.update { it.copy(elapsedSeconds = elapsedSec) }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                keepAlive?.end()
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.ERROR,
                        errorMessage = e.message?.let(UiText::Plain) ?: UiText.of(R.string.practice_error_recording)
                    )
                }
            }
        }
    }

    /** The live coach for a new recording, or null when it is off or cannot run (LC5, LC8). */
    private suspend fun prepareLiveCoach(): LiveCoachSession? {
        val level = speechSettingsRepository.getLiveCoachLevel()
        if (level == LiveCoachLevel.OFF) return null
        val hasVad = modelRepository.getInstalledModelsByRole(ModelRole.VAD).any { it.status == ModelStatus.INSTALLED }
        val vibrate = speechSettingsRepository.getLiveCoachVibration()
        _uiState.update { it.copy(liveCoachNeedsVadModel = !hasVad, vibrateOnNudge = vibrate) }
        if (!hasVad) return null
        // Reports come newest first; the threshold wants oldest first (LC4).
        val p90s = recordingRepository.getAllSpeechReports().mapNotNull { it.syllableRateP90 }.reversed()
        return LiveCoachSession(level, SyllableRateEstimator.personalThreshold(p90s))
    }

    private fun showNudge(nudge: LiveNudge) {
        _uiState.update { it.copy(activeNudge = nudge) }
        nudgeClearJob?.cancel()
        nudgeClearJob = viewModelScope.launch {
            delay(NUDGE_VISIBLE_MS)
            _uiState.update { if (it.activeNudge == nudge) it.copy(activeNudge = null) else it }
        }
    }

    fun pauseRecording() {
        if (_uiState.value.recordingState != RecordingState.RECORDING) return
        viewModelScope.launch {
            try {
                audioRecorder.pause()
                _uiState.update { it.copy(recordingState = RecordingState.PAUSED) }
                keepAlive?.setPaused(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message?.let(UiText::Plain)) }
            }
        }
    }

    fun resumeRecording() {
        if (_uiState.value.recordingState != RecordingState.PAUSED) return
        viewModelScope.launch {
            try {
                audioRecorder.resume()
                _uiState.update { it.copy(recordingState = RecordingState.RECORDING) }
                keepAlive?.setPaused(false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message?.let(UiText::Plain)) }
            }
        }
    }

    fun stopRecording() = stopRecordingIn(viewModelScope)

    /** [scope] outlives the screen when the user is leaving it (U2e-2): stopping must finish. */
    private fun stopRecordingIn(scope: CoroutineScope) {
        if (_uiState.value.recordingState != RecordingState.RECORDING &&
            _uiState.value.recordingState != RecordingState.PAUSED) return
        if (_uiState.value.isStopping) return
        _uiState.update { it.copy(isStopping = true) }

        scope.launch {
            try {
                val info = audioRecorder.stop()
                keepAlive?.end()
                recordingJob?.cancel()
                recordingJob = null
                recordedNudges = liveCoach?.nudges.orEmpty()
                liveCoach = null
                nudgeClearJob?.cancel()

                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.STOPPED,
                        isStopping = false,
                        lastRecordingUri = info.uri,
                        lastRecordingDurationMs = info.durationMs,
                        activeNudge = null,
                        liveCoachNeedsVadModel = false
                    )
                }
                resetLevelMeter(keepHistory = true)

                // A take that is left behind is offered on Home (PLAN.md U2e-2).
                pendingAnalyses?.markStopped(info.uri, _uiState.value.selectedExercise.id, _uiState.value.storyId, info.durationMs)

                // Prepare audio player for reviewing the recording
                audioPlayer.prepare(info.uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                keepAlive?.end()
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.ERROR,
                        isStopping = false,
                        errorMessage = e.message?.let(UiText::Plain) ?: UiText.of(R.string.practice_error_stop)
                    )
                }
            }
        }
    }

    fun analyzeRecording(onNavigateToAnalytics: (String) -> Unit) {
        val uri = _uiState.value.lastRecordingUri ?: return
        val durationMs = _uiState.value.lastRecordingDurationMs

        val alreadyAnalyzedId = _uiState.value.analyzedRecordingId
        if (alreadyAnalyzedId != null) {
            onNavigateToAnalytics(alreadyAnalyzedId)
            return
        }

        // Claim the analysis atomically before launching, so a second tap cannot start a
        // duplicate run that saves the session twice (F18).
        var claimed = false
        _uiState.update {
            claimed = !it.isAnalyzing
            if (claimed) it.copy(isAnalyzing = true, errorMessage = null, analysisStages = ProcessingProgress.of(ProcessingProgress.SPEECH_ANALYSIS)) else it
        }
        if (!claimed) return

        val exerciseId = _uiState.value.selectedExercise.id
        val storyId = _uiState.value.storyId
        val nudges = recordedNudges
        (applicationScope ?: viewModelScope).launch(dispatchers.default) {
            try {
                pendingAnalyses?.markStarted(uri, exerciseId, storyId, durationMs)
                val result = analysisPipeline.analyse(
                    uri = uri,
                    durationMs = durationMs,
                    liveNudges = nudges,
                    onStage = { stage -> _uiState.update { it.copy(analysisStages = it.analysisStages?.start(stage)) } }
                ) { recordingId, createdAt, totalDurationMs ->
                    // A completed PRACTICE session so this recording's assessments can feed skills (M10 Task 3a).
                    sessionRepository?.let { sessions ->
                        val session = PracticeSessions.create(
                            recordingId = recordingId,
                            exerciseId = exerciseId,
                            startedAt = createdAt - totalDurationMs,
                            endedAt = createdAt
                        )
                        sessions.saveSession(session)
                        session.id
                    }
                }
                val recordingId = result.recordingId
                val sessionId = sessionRepository?.let { PracticeSessions.sessionIdFor(recordingId) }

                learningRepository?.recordExerciseAttempt(
                    ExerciseAttempt(
                        id = UUID.randomUUID().toString(),
                        exerciseId = exerciseId,
                        sessionId = sessionId,
                        completedAt = System.currentTimeMillis(),
                        score = null,
                        notes = "Practice recording $recordingId",
                        storyId = storyId
                    )
                )
                pendingAnalyses?.markFinished(uri)

                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisStages = it.analysisStages?.complete(),
                        analyzedRecordingId = recordingId
                    )
                }

                withContext(dispatchers.main) {
                    // The analysis is saved either way; only open its report if the user is still here.
                    if (!isCleared) onNavigateToAnalytics(recordingId)
                }
            } catch (e: SpeechAnalysisPipeline.RecordingMissing) {
                _uiState.update { it.copy(isAnalyzing = false, analysisStages = it.analysisStages?.fail(), errorMessage = e.message?.let(UiText::Plain)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisStages = it.analysisStages?.fail(),
                        errorMessage = UiText.of(R.string.practice_analysis_failed, e.message.orEmpty())
                    )
                }
            }
        }
    }

    /**
     * Reopens a recording whose analysis was cut short by the app being killed (PLAN.md U2d): the
     * same exercise or story, the take ready to play and to analyse, as if just stopped. Live
     * nudges shown while it was recorded are not kept, so its report has none.
     */
    fun restoreInterruptedTake(audioFileName: String) {
        val store = pendingAnalyses ?: return
        val state = _uiState.value
        if (state.recordingState != RecordingState.IDLE || state.lastRecordingUri != null) return
        viewModelScope.launch {
            val pending = store.findInterrupted(audioFileName) ?: return@launch
            selectExerciseById(pending.exerciseId, pending.storyId)
            val uri = store.audioPathOf(pending)
            recordedNudges = emptyList()
            _uiState.update {
                it.copy(
                    recordingState = RecordingState.STOPPED,
                    lastRecordingUri = uri,
                    lastRecordingDurationMs = pending.durationMs,
                    analyzedRecordingId = null,
                    analysisStages = null,
                    errorMessage = null
                )
            }
            audioPlayer.prepare(uri)
        }
    }

    /**
     * "Record again". A take that is stopped and not analysed would be lost, so the user is asked
     * first; the take stays ready to play and analyse until [confirmRetake] (UX redesign 3.4).
     */
    fun requestRetake() {
        val state = _uiState.value
        if (state.recordingState == RecordingState.STOPPED && state.lastRecordingUri != null) {
            _uiState.update { it.copy(confirmRetake = true) }
        } else {
            resetRecording()
        }
    }

    fun cancelRetake() {
        _uiState.update { it.copy(confirmRetake = false) }
    }

    /**
     * The user chose to discard the take. Its encrypted file is deleted, unless it was analysed:
     * then it belongs to a saved recording, which Recordings manages.
     */
    fun confirmRetake() {
        val state = _uiState.value
        val uri = state.lastRecordingUri
        val unsaved = uri != null && state.analyzedRecordingId == null && !state.isAnalyzing
        resetRecording()
        if (unsaved) {
            (applicationScope ?: viewModelScope).launch(dispatchers.io) {
                java.io.File(uri!!).delete()
                pendingAnalyses?.markFinished(uri)
            }
        }
    }

    fun resetRecording() {
        recordingJob?.cancel()
        recordingJob = null

        viewModelScope.launch {
            audioPlayer.release()
        }

        _uiState.update {
            it.copy(
                recordingState = RecordingState.IDLE,
                elapsedSeconds = 0L,
                lastRecordingUri = null,
                lastRecordingDurationMs = 0L,
                analyzedRecordingId = null,
                analysisStages = null,
                isAnalyzing = false,
                confirmRetake = false,
                errorMessage = null
            )
        }
    }

    fun playAudio() {
        viewModelScope.launch {
            audioPlayer.play()
        }
    }

    fun pauseAudio() {
        viewModelScope.launch {
            audioPlayer.pause()
        }
    }

    fun seekAudio(positionMs: Long) {
        viewModelScope.launch {
            audioPlayer.seekTo(positionMs)
        }
    }

    fun stopAudio() {
        viewModelScope.launch {
            audioPlayer.stop()
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /**
     * The user confirmed leaving Practice. A recording in progress is stopped and kept (Home offers
     * it); a take already stopped is left as it is. Nothing is thrown away by leaving (U2e-2).
     */
    fun leave() {
        stopRecordingIn(applicationScope ?: viewModelScope)
    }

    override fun onCleared() {
        super.onCleared()
        isCleared = true
        // Gone by a route the back guard did not cover (a tab, the system): keep what was recorded.
        applicationScope?.let(::stopRecordingIn)
        recordingJob?.cancel()
        keepAlive?.end()
        // viewModelScope is already cancelled here, so a launch on it never runs (F17). On the
        // main thread Main.immediate runs the release synchronously; NonCancellable lets it finish.
        CoroutineScope(dispatchers.main.immediate + NonCancellable).launch {
            audioPlayer.release()
        }
    }

    /** Silences the meter; after a stop the waveform stays on screen ([keepHistory]). */
    private fun resetLevelMeter(keepHistory: Boolean) {
        if (!keepHistory) amplitudeHistory.clear()
        _levelMeter.value = LevelMeterState(recentAmplitudes = amplitudeHistory.toList())
    }

    private data class LevelFrame(val timestampMs: Long, val nudge: LiveNudge?, val dbfs: Double)

    companion object {
        /** How long a live nudge stays on screen (decision 51). */
        const val NUDGE_VISIBLE_MS = 3_000L
    }
}
