package com.assistant.feature.practice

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
    val liveRmsDbfs: Double = -100.0,
    val normalizedLevel: Float = 0.0f,
    val recentAmplitudes: List<Float> = emptyList(),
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
    private val alignmentEngine: ForcedAlignmentEngine? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    var workDispatcher: CoroutineDispatcher = Dispatchers.Default

    private var recordingJob: Job? = null
    private var nudgeClearJob: Job? = null
    private var liveCoach: LiveCoachSession? = null
    /** Nudges shown during the last recording, stored with its report (LC7). */
    private var recordedNudges: List<LiveNudge> = emptyList()

    init {
        loadConsentStatus()
        observePlaybackState()
    }

    private fun loadConsentStatus() {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            val hasConsent = if (profile != null) {
                PreferenceJsonHelper.getBoolean(profile.preferencesJson, "recordingConsent", false)
            } else {
                false
            }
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
            val current = profileRepository.getProfile() ?: UserProfile(name = "", goals = "")
            val updatedJson = PreferenceJsonHelper.setBoolean(current.preferencesJson, "recordingConsent", true)
            profileRepository.saveProfile(
                current.copy(
                    preferencesJson = updatedJson,
                    updatedAt = System.currentTimeMillis()
                )
            )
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
                recentAmplitudes = emptyList(),
                liveRmsDbfs = -100.0,
                normalizedLevel = 0.0f,
                analyzedRecordingId = null,
                isAnalyzing = false,
                errorMessage = null
            )
        }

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
                stream.collect { (frame, nudge) ->
                    nudge?.let(::showNudge)
                    val dbfs = calculateRmsDbfs(frame.samples)
                    val normalized = dbfsToNormalized(dbfs)
                    val elapsedSec = frame.timestampMs / 1000L

                    _uiState.update { state ->
                        val updatedAmplitudes = (state.recentAmplitudes + normalized).takeLast(30)
                        state.copy(
                            elapsedSeconds = elapsedSec,
                            liveRmsDbfs = dbfs,
                            normalizedLevel = normalized,
                            recentAmplitudes = updatedAmplitudes
                        )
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
                        liveCoachNeedsVadModel = false,
                        liveRmsDbfs = -100.0,
                        normalizedLevel = 0.0f
                    )
                }

                // Prepare audio player for reviewing the recording
                audioPlayer.prepare(info.uri)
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

        if (_uiState.value.isAnalyzing) return

        viewModelScope.launch(workDispatcher) {
            _uiState.update { it.copy(isAnalyzing = true, analysisProgress = "Reading audio...") }
            try {
                val file = File(uri)
                if (!file.exists()) {
                    _uiState.update {
                        it.copy(isAnalyzing = false, errorMessage = "Recording file not found on disk")
                    }
                    return@launch
                }

                // 1. Decrypt audio to PCM ShortArray
                val pcm = audioCipher.decryptToShortArray(file)
                val totalDurationMs = if (durationMs > 0) durationMs else (pcm.size * 1000L) / 16000L

                _uiState.update { it.copy(analysisProgress = "Detecting speech segments...") }

                // 2. VAD Segmentation
                val frameSize = 512
                val framesFlow = flow {
                    var offset = 0
                    var timestampMs = 0L
                    while (offset < pcm.size) {
                        val end = minOf(offset + frameSize, pcm.size)
                        val chunk = pcm.copyOfRange(offset, end)
                        val frame = if (chunk.size == frameSize) chunk else chunk.copyOf(frameSize)
                        emit(AudioFrame(samples = frame, sampleRate = 16000, timestampMs = timestampMs))
                        timestampMs += (frameSize * 1000L) / 16000L
                        offset += frameSize
                    }
                }

                val segments = mutableListOf<SpeechSegment>()
                vadEngine.segments(framesFlow).collect { seg ->
                    segments.add(seg)
                }

                _uiState.update { it.copy(analysisProgress = "Transcribing audio...") }

                // 3. ASR Transcription
                // Uses the installed speech recognition model (catalog role ASR). With none
                // installed the transcript stays empty and only the acoustic metrics are shown.
                if (!asrEngine.isLoaded) {
                    modelRepository.getInstalledModelsByRole(ModelRole.ASR)
                        .firstOrNull { it.status == ModelStatus.INSTALLED }
                        ?.let { asrEngine.load(it) }
                }

                // One call per chunk of speech, at most 28 s each, at its real offset (decision 38):
                // Whisper covers 30 s per call, so one call for the whole recording lost words.
                val samplesPerMs = 16
                fun chunkPcm(chunk: AsrChunk): ShortArray {
                    val from = (chunk.startMs * samplesPerMs).toInt().coerceIn(0, pcm.size)
                    val to = (chunk.endMs * samplesPerMs).toInt().coerceIn(from, pcm.size)
                    return pcm.copyOfRange(from, to)
                }
                val chunkResults = if (asrEngine.isLoaded) {
                    AsrChunkPlanner.plan(segments, totalMs = pcm.size.toLong() / samplesPerMs)
                        .map { chunk -> chunk to asrEngine.transcribe(chunkPcm(chunk), offsetMs = chunk.startMs) }
                } else {
                    emptyList()
                }
                val recognisedText = chunkResults.joinToString(" ") { it.second.text.trim() }.trim()

                // 3b. Word timing from the optional speech-timing model (P2.2 Task 4, decision 47).
                // Whisper is unloaded first: the two are never resident together.
                val alignerModel = alignmentEngine?.let {
                    modelRepository.getInstalledModelsByRole(ModelRole.ASR_ALIGNER)
                        .firstOrNull { it.status == ModelStatus.INSTALLED }
                }
                var alignedShare: Double? = null
                var timedWords = chunkResults.flatMap { it.second.words }
                if (alignmentEngine != null && alignerModel != null && timedWords.isNotEmpty()) {
                    _uiState.update { it.copy(analysisProgress = "Timing words...") }
                    asrEngine.unload()
                    if (alignmentEngine.load(alignerModel) is com.assistant.domain.llm.LoadResult.Success) {
                        try {
                            val aligned = chunkResults.map { (chunk, part) ->
                                val alignment = alignmentEngine.align(chunkPcm(chunk), chunk.startMs, part.text)
                                TranscriptAligner.apply(part.words, alignment.words)
                            }
                            timedWords = aligned.flatMap { it.words }
                            alignedShare = aligned.sumOf { it.modelTimedCount }.toDouble() / timedWords.size
                        } finally {
                            alignmentEngine.unload()
                        }
                    }
                }
                val asrResult = AsrResult(text = recognisedText, words = timedWords)
                val timingMeasured = (alignedShare ?: 0.0) >= TranscriptAligner.MEASURED_SHARE

                _uiState.update { it.copy(analysisProgress = "Calculating speech metrics...") }

                // 4. Compute metrics
                val fillerLexicon = speechSettingsRepository.getFillerLexicon()
                val report = SpeechMetricsCalculator.compute(
                    pcm = pcm,
                    sampleRate = 16000,
                    totalDurationMs = totalDurationMs,
                    segments = segments,
                    words = asrResult.words,
                    fillerLexicon = fillerLexicon,
                    // Aligned times count as real timestamps for pace windows and pauses (AS6).
                    capabilities = asrEngine.capabilities.let { if (timingMeasured) it.copy(wordTimestamps = true) else it }
                ).copy(alignedWordShare = alignedShare, liveNudges = recordedNudges)

                _uiState.update { it.copy(analysisProgress = "Saving report...") }

                // 5. Apply retention policy and persist
                val retentionPolicy = speechSettingsRepository.getAudioRetentionPolicy()
                val retentionDeadline = when (retentionPolicy) {
                    AudioRetentionPolicy.KEEP_FOREVER -> null
                    AudioRetentionPolicy.THIRTY_DAYS -> System.currentTimeMillis() + (30L * 24 * 3600 * 1000)
                    AudioRetentionPolicy.DELETE_AFTER_ANALYSIS -> null
                }

                val savedPath = if (retentionPolicy == AudioRetentionPolicy.DELETE_AFTER_ANALYSIS) {
                    file.delete()
                    ""
                } else {
                    file.absolutePath
                }

                val recordingId = UUID.randomUUID().toString()
                val recordingItem = RecordingItem(
                    id = recordingId,
                    filePath = savedPath,
                    durationMs = totalDurationMs,
                    sampleRate = 16000,
                    fileSizeBytes = if (savedPath.isNotEmpty()) file.length() else 0L,
                    createdAt = System.currentTimeMillis(),
                    retentionDeadline = retentionDeadline
                )

                // A completed PRACTICE session so this recording's assessments can feed skills (M10 Task 3a).
                val sessionId = sessionRepository?.let { sessions ->
                    val session = PracticeSessions.create(
                        recordingId = recordingId,
                        exerciseId = _uiState.value.selectedExercise.id,
                        startedAt = recordingItem.createdAt - totalDurationMs,
                        endedAt = recordingItem.createdAt
                    )
                    sessions.saveSession(session)
                    session.id
                }

                recordingRepository.saveRecording(
                    recording = recordingItem,
                    words = asrResult.words,
                    report = report,
                    asrModelId = asrEngine.loadedModel?.id ?: "whisper-base.en",
                    sessionId = sessionId
                )

                learningRepository?.recordExerciseAttempt(
                    ExerciseAttempt(
                        id = UUID.randomUUID().toString(),
                        exerciseId = _uiState.value.selectedExercise.id,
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
                    onNavigateToAnalytics(recordingId)
                }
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
                recentAmplitudes = emptyList(),
                liveRmsDbfs = -100.0,
                normalizedLevel = 0.0f,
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
        recordingJob?.cancel()
        viewModelScope.launch {
            audioPlayer.release()
        }
    }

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

internal object PreferenceJsonHelper {
    fun getBoolean(json: String, key: String, default: Boolean = false): Boolean {
        val regex = Regex("\"$key\"\\s*:\\s*(true|false)", RegexOption.IGNORE_CASE)
        val match = regex.find(json) ?: return default
        return match.groupValues[1].toBoolean()
    }

    fun setBoolean(json: String, key: String, value: Boolean): String {
        val regex = Regex("\"$key\"\\s*:\\s*(true|false)", RegexOption.IGNORE_CASE)
        return if (regex.containsMatchIn(json)) {
            json.replace(regex, "\"$key\": $value")
        } else {
            val trimmed = json.trim()
            if (trimmed == "{}" || trimmed.isEmpty()) {
                "{\"$key\": $value}"
            } else if (trimmed.endsWith("}")) {
                trimmed.dropLast(1) + ", \"$key\": $value}"
            } else {
                "{\"$key\": $value}"
            }
        }
    }
}
