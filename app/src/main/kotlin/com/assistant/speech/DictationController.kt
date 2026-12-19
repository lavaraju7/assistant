package com.assistant.speech

import com.assistant.R
import com.assistant.di.AppModule
import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.speech.AsrChunkPlanner
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.DictationFit
import com.assistant.domain.speech.DictationText
import com.assistant.domain.speech.RecordingTarget
import com.assistant.domain.speech.SpeechAudio
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.VadEngine
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.ui.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** What the dictation mic is doing, and for which field ([owner]) (CC12). Only one field at a time. */
sealed interface DictationState {
    data object Idle : DictationState
    data class Listening(val owner: String, val seconds: Int) : DictationState
    data class Transcribing(val owner: String) : DictationState

    /** Shown to the user once, then cleared with [DictationController.dismiss]. */
    data class Failed(val owner: String, val message: UiText) : DictationState
}

/**
 * Speech to text for any field (CC12): records, transcribes with the installed speech model and
 * hands back the words. The audio is a temporary encrypted file that is deleted at once; nothing
 * is saved, nothing becomes a recording, and no session or score is touched.
 */
@Singleton
class DictationController @Inject constructor(
    private val audioRecorder: AudioRecorder,
    private val audioCipher: AudioStorageCipher,
    private val vadEngine: VadEngine,
    private val asrEngine: AsrEngine,
    private val modelRepository: ModelRepository,
    private val residencyManager: ModelResidencyManager,
    private val dispatchers: AppDispatchers,
    @Named(AppModule.DICTATION_DIR) private val dictationDir: File,
    @Named(AppModule.APPLICATION_SCOPE) private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    val state: StateFlow<DictationState> = _state.asStateFlow()

    private val lock = Mutex()
    private var recordJob: Job? = null
    private var file: File? = null

    /**
     * True once this dictation's own capture has delivered audio. [AudioRecorder.stop] stops
     * whichever recording is active, so it is only called when that is surely ours: a Practice
     * recording running in the background must never be ended by a field's mic.
     */
    @Volatile
    private var capturing = false

    /** Starts listening for [owner]. A refusal is in [state] as [DictationState.Failed]. */
    suspend fun start(owner: String) = lock.withLock {
        if (_state.value != DictationState.Idle) return@withLock
        val hasSpeechModel = modelRepository.getInstalledModelsByRole(ModelRole.ASR)
            .any { it.status == ModelStatus.INSTALLED }
        if (!hasSpeechModel) {
            _state.value = DictationState.Failed(owner, UiText.of(R.string.dictation_error_no_model))
            return@withLock
        }
        // A crash can leave a recording behind; nothing is kept, so none is wanted.
        dictationDir.listFiles()?.forEach { it.delete() }
        dictationDir.mkdirs()
        val target = File(dictationDir, "dictation_${UUID.randomUUID()}.encwav")
        file = target
        capturing = false
        _state.value = DictationState.Listening(owner, seconds = 0)
        recordJob = scope.launch {
            try {
                audioRecorder.start(RecordingTarget(UUID.randomUUID().toString(), target.absolutePath))
                    .collect { frame ->
                        capturing = true
                        val seconds = (frame.timestampMs / 1000).toInt()
                        _state.value.let { s ->
                            if (s is DictationState.Listening && s.owner == owner && s.seconds != seconds) {
                                _state.value = s.copy(seconds = seconds)
                            }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Most often the recorder is busy with a Practice recording.
                fail(owner, UiText.of(R.string.dictation_error_recorder))
                discardFile()
            }
        }
    }

    /**
     * Stops listening and returns what was said, or null when nothing can be inserted; a null with
     * an error is in [state] as [DictationState.Failed].
     */
    suspend fun finish(owner: String): String? = lock.withLock {
        val current = _state.value
        if (current !is DictationState.Listening || current.owner != owner) return@withLock null
        _state.value = DictationState.Transcribing(owner)
        try {
            stopOwnCapture()
            // Sound tags are not words: a recording of only a cough or a hum is "nothing heard".
            val text = DictationText.clean(file?.let { transcribe(it) }.orEmpty(), DictationFit.TEXT)
            if (text.isBlank()) {
                fail(owner, UiText.of(R.string.dictation_error_nothing_heard))
                null
            } else {
                _state.value = DictationState.Idle
                text
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { runCatching { stopOwnCapture() } }
            _state.value = DictationState.Idle
            throw e
        } catch (e: Exception) {
            fail(owner, UiText.of(R.string.dictation_error_failed))
            null
        } finally {
            discardFile()
        }
    }

    /** Throws the recording away without transcribing it, if [owner] is the one listening. */
    suspend fun cancel(owner: String) = lock.withLock {
        val current = _state.value
        val mine = (current as? DictationState.Listening)?.owner == owner ||
            (current as? DictationState.Transcribing)?.owner == owner
        if (!mine) return@withLock
        withContext(NonCancellable) {
            runCatching { stopOwnCapture() }
            discardFile()
            _state.value = DictationState.Idle
        }
    }

    /** [cancel] for a screen that is going away and cannot wait for it. */
    fun abandon(owner: String) {
        scope.launch { cancel(owner) }
    }

    /** Clears a shown error. */
    fun dismiss(owner: String) {
        val s = _state.value
        if (s is DictationState.Failed && s.owner == owner) _state.value = DictationState.Idle
    }

    /**
     * Ends this dictation's capture. [AudioRecorder.stop] flushes the last frames, but only once
     * the capture is surely ours; cancelling the job then frees the recorder only if this job
     * opened it, so a refused start (the recorder busy with Practice) leaves that recording alone.
     */
    private suspend fun stopOwnCapture() {
        if (capturing) audioRecorder.runCatching { stop() }
        capturing = false
        recordJob?.cancelAndJoin()
        recordJob = null
    }

    private fun fail(owner: String, message: UiText) {
        _state.value = DictationState.Failed(owner, message)
    }

    private fun discardFile() {
        file?.delete()
        file = null
    }

    private suspend fun transcribe(source: File): String {
        if (!source.exists()) return ""
        val pcm = withContext(dispatchers.default) { audioCipher.decryptToShortArray(source) }
        val totalMs = SpeechAudio.durationMs(pcm.size.toLong())
        if (totalMs < MIN_SPEECH_MS) return ""

        val segments = mutableListOf<SpeechSegment>()
        vadEngine.segments(framesOf(pcm)).collect { segments.add(it) }

        val samplesPerMs = 16
        val chunks = AsrChunkPlanner.plan(segments, totalMs = pcm.size.toLong() / samplesPerMs)
        return residencyManager.withModel(ModelRole.ASR) {
            chunks.map { chunk ->
                val from = (chunk.startMs * samplesPerMs).toInt().coerceIn(0, pcm.size)
                val to = (chunk.endMs * samplesPerMs).toInt().coerceIn(from, pcm.size)
                asrEngine.transcribe(pcm.copyOfRange(from, to), offsetMs = 0L).text.trim()
            }.joinToString(" ").trim()
        }
    }

    private fun framesOf(pcm: ShortArray): Flow<AudioFrame> = flow {
        var offset = 0
        var timestampMs = 0L
        while (offset < pcm.size) {
            val end = minOf(offset + FRAME_SIZE, pcm.size)
            val chunk = pcm.copyOfRange(offset, end).let { if (it.size == FRAME_SIZE) it else it.copyOf(FRAME_SIZE) }
            emit(AudioFrame(samples = chunk, sampleRate = SpeechAudio.SAMPLE_RATE_HZ, timestampMs = timestampMs))
            timestampMs += SpeechAudio.durationMs(FRAME_SIZE.toLong())
            offset += FRAME_SIZE
        }
    }

    companion object {
        /** A dictation stops itself here, so the audio held in memory and the wait stay bounded. */
        const val MAX_SECONDS = 120

        /** Shorter than this is a stray tap, not speech. */
        const val MIN_SPEECH_MS = 300L
        private const val FRAME_SIZE = 512
    }
}
