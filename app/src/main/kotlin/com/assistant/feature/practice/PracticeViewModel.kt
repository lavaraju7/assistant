package com.assistant.feature.practice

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
import com.assistant.domain.speech.ForcedAlignmentEngine
import com.assistant.domain.speech.TranscriptAligner
import com.assistant.domain.speech.AsrEngine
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
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.speech.SpeechAnalysisPipeline
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
import kotlin.math.log10
import kotlin.math.sqrt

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
    val showConsentDialog: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val showPermissionRationale: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val lastRecordingUri: String? = null,
    val lastRecordingDurationMs: Long = 0L,
    val playbackState: PlaybackState = PlaybackState(),
    val isAnalyzing: Boolean = false,
    val analysisProgress: String = "",
    val analyzedRecordingId: String? = null,
    val errorMessage: String? = null,
    /** The live nudge on screen now (P2.3), cleared after [PracticeViewModel.NUDGE_VISIBLE_MS]. */
    val activeNudge: LiveNudge? = null,
    /** Whether the screen should vibrate when a nudge appears (decision 51). */
    val vibrateOnNudge: Boolean = false,
    /** True while recording when the live coach is wanted but no VAD model is installed. */
    val liveCoachNeedsVadModel: Boolean = false
)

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
        const val SILENT_DBFS = -100.0
        const val METER_HISTORY = 30
    }
}

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val audioRecorder: AudioRecorder,
    private val audioPlayer: AudioPlayer,
    private val profileRepository: UserProfileRepository,
    @Named("recordingsDir") private val recordingsDir: File,
    private val audioCipher: AudioStorageCipher,
    private val vadEngine: VadEngine,
    private val asrEngine: AsrEngine,
    private val modelRepository: ModelRepository,
    private val recordingRepository: RecordingRepository,
    private val speechSettingsRepository: SpeechSettingsRepository,
    private val learningRepository: LearningRepository? = null,
    private val sessionRepository: SessionRepository? = null,
    /** Optional speech-timing model (P2.2, decision 47); null in tests that do not need it. */
    private val alignmentEngine: ForcedAlignmentEngine? = null,
    /**
     * App-wide scope for the analysis, so leaving the screen does not cancel it half-done (F18).
     * Null in tests that do not need it: the analysis then runs in [viewModelScope].
     */
    @Named(AppModule.APPLICATION_SCOPE) private val applicationScope: CoroutineScope? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    private val _levelMeter = MutableStateFlow(LevelMeterState())
    /** Frame-rate meter state, separate from [uiState] on purpose (O7). */
    val levelMeter: StateFlow<LevelMeterState> = _levelMeter.asStateFlow()
    /** Ring of the newest levels; only touched on the collecting (main) coroutine. */
    private val amplitudeHistory = ArrayDeque<Float>(LevelMeterState.METER_HISTORY)

    var workDispatcher: CoroutineDispatcher = Dispatchers.Default

    private var recordingJob: Job? = null
    /** Set on the main thread when the screen is gone; read there before navigating. */
    private var isCleared = false
    private var nudgeClearJob: Job? = null
    private var liveCoach: LiveCoachSession? = null
    /** Nudges shown during the last recording, stored with its report (LC7). */
    private var recordedNudges: List<LiveNudge> = emptyList()

    /** Shared with interviews (P2.5 Task 8); built here so the constructor is unchanged. */
    private val analysisPipeline = SpeechAnalysisPipeline(
        audioCipher, vadEngine, asrEngine, modelRepository, recordingRepository, speechSettingsRepository, alignmentEngine
    )

    init {
        loadConsentStatus()
        observePlaybackState()
    }

    private fun loadConsentStatus() {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            val hasConsent = profile != null && ProfilePreferences.hasRecordingConsent(profile.preferencesJson)
            _uiState.update { it.copy(hasConsent = hasConsent) }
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
            _uiState.update { it.copy(selectedExercise = exercise) }
        }
    }

    fun selectExerciseById(exerciseId: String) {
        val match = _uiState.value.exercises.find { it.id == exerciseId }
        if (match != null && (_uiState.value.recordingState == RecordingState.IDLE || _uiState.value.recordingState == RecordingState.STOPPED)) {
            _uiState.update { it.copy(selectedExercise = match) }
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
                isAnalyzing = false,
                errorMessage = null
            )
        }
        resetLevelMeter(keepHistory = false)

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
                        .flowOn(workDispatcher)
                }
                // The level is computed on the work dispatcher, not per frame on the main thread (O7).
                stream.map { (frame, nudge) -> LevelFrame(frame.timestampMs, nudge, calculateRmsDbfs(frame.samples)) }
                    .flowOn(workDispatcher)
                    .collect { (timestampMs, nudge, dbfs) ->
                    nudge?.let(::showNudge)
                    val normalized = dbfsToNormalized(dbfs)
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
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.ERROR,
                        errorMessage = e.message ?: "Recording error occurred"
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message) }
            }
        }
    }

    fun resumeRecording() {
        if (_uiState.value.recordingState != RecordingState.PAUSED) return
        viewModelScope.launch {
            try {
                audioRecorder.resume()
                _uiState.update { it.copy(recordingState = RecordingState.RECORDING) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message) }
            }
        }
    }

    fun stopRecording() {
        if (_uiState.value.recordingState != RecordingState.RECORDING &&
            _uiState.value.recordingState != RecordingState.PAUSED) return

        viewModelScope.launch {
            try {
                val info = audioRecorder.stop()
                recordingJob?.cancel()
                recordingJob = null
                recordedNudges = liveCoach?.nudges.orEmpty()
                liveCoach = null
                nudgeClearJob?.cancel()

                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.STOPPED,
                        lastRecordingUri = info.uri,
                        lastRecordingDurationMs = info.durationMs,
                        activeNudge = null,
                        liveCoachNeedsVadModel = false
                    )
                }
                resetLevelMeter(keepHistory = true)

                // Prepare audio player for reviewing the recording
                audioPlayer.prepare(info.uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.ERROR,
                        errorMessage = e.message ?: "Failed to stop recording"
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
            if (claimed) it.copy(isAnalyzing = true, analysisProgress = "Reading audio...") else it
        }
        if (!claimed) return

        val exerciseId = _uiState.value.selectedExercise.id
        val nudges = recordedNudges
        (applicationScope ?: viewModelScope).launch(workDispatcher) {
            try {
                val result = analysisPipeline.analyse(
                    uri = uri,
                    durationMs = durationMs,
                    liveNudges = nudges,
                    onProgress = { step -> _uiState.update { it.copy(analysisProgress = step) } }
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
                        notes = "Practice recording $recordingId"
                    )
                )

                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisProgress = "",
                        analyzedRecordingId = recordingId
                    )
                }

                withContext(Dispatchers.Main) {
                    // The analysis is saved either way; only open its report if the user is still here.
                    if (!isCleared) onNavigateToAnalytics(recordingId)
                }
            } catch (e: SpeechAnalysisPipeline.RecordingMissing) {
                _uiState.update { it.copy(isAnalyzing = false, errorMessage = e.message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisProgress = "",
                        errorMessage = "Analysis failed: ${e.message}"
                    )
                }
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
                isAnalyzing = false,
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

    override fun onCleared() {
        super.onCleared()
        isCleared = true
        recordingJob?.cancel()
        // viewModelScope is already cancelled here, so a launch on it never runs (F17). On the
        // main thread Main.immediate runs the release synchronously; NonCancellable lets it finish.
        CoroutineScope(Dispatchers.Main.immediate + NonCancellable).launch {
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

        fun calculateRmsDbfs(samples: ShortArray): Double {
            if (samples.isEmpty()) return -100.0
            var sumSquares = 0.0
            for (s in samples) {
                val norm = s.toDouble() / 32768.0
                sumSquares += norm * norm
            }
            val rms = sqrt(sumSquares / samples.size)
            if (rms <= 1e-5) return -100.0
            val dbfs = 20.0 * log10(rms)
            return dbfs.coerceIn(-100.0, 0.0)
        }

        fun dbfsToNormalized(dbfs: Double): Float {
            val clamped = dbfs.coerceIn(-60.0, 0.0)
            return ((clamped + 60.0) / 60.0).toFloat()
        }
    }
}
