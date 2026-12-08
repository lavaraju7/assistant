package com.assistant.testing

import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ManagedEngine
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AsrResult
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.RecordingInfo
import com.assistant.domain.speech.RecordingTarget
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.VadActivity
import com.assistant.domain.speech.VadEngine
import com.assistant.engine.speech.audio.AudioStorageCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** Shared speech fakes for app unit tests (PRAGMA_FINDINGS G3). */

/** Writes [seconds] of a 180 Hz tone as an encrypted recording, as the recorder would. */
fun writeEncryptedTone(cipher: AudioStorageCipher, file: File, seconds: Double = 1.0): File {
    cipher.createEncryptedWriter(file).use { writer ->
        writer.writeChunk(ShortArray((16_000 * seconds).toInt()) { i -> (8000 * sin(2 * PI * 180 * i / 16_000)).toInt().toShort() })
    }
    return file
}

/** Calls all audio one speech segment; [activity] marks every frame as speech and counts them. */
class WholeClipVad : VadEngine {
    var activityFrames = 0
    override fun segments(pcm: Flow<AudioFrame>): Flow<SpeechSegment> = flow {
        var last = 0L
        pcm.collect { last = it.timestampMs + 32 }
        emit(SpeechSegment(0, last, isSpeech = true))
    }
    override fun activity(pcm: Flow<AudioFrame>): Flow<VadActivity> = pcm.map { activityFrames++; VadActivity(it, isSpeech = true) }
}

/** A recogniser that always hears [words]; also a [ManagedEngine], so residency can load it. Logs to [events]. */
class FakeAsrEngine(
    private val words: List<AsrWord> = listOf(AsrWord("Hello", 100, 400), AsrWord("world", 500, 900)),
    private val events: MutableList<String> = mutableListOf()
) : AsrEngine, ManagedEngine {
    private var model: InstalledModel? = null
    override val role = ModelRole.ASR
    override val isLoaded get() = model != null
    override val loadedModel get() = model
    override suspend fun load(model: InstalledModel): LoadResult { events += "asr.load"; this.model = model; return LoadResult.Success(model.id) }
    override suspend fun transcribe(pcm: ShortArray, offsetMs: Long) = AsrResult(words.joinToString(" ") { it.word }, words)
    override suspend fun unload() { events += "asr.unload"; model = null }
    override val capabilities = AsrCapabilities(wordTimestamps = true, confidence = false, punctuation = true, keepsFillers = false)
}

/** Emits [frameCount] silent 100 ms frames; [stop] reports the target it was started with. */
class FakeAudioRecorder(private val frameCount: Int = 3) : AudioRecorder {
    var target: RecordingTarget? = null
    override fun start(target: RecordingTarget): Flow<AudioFrame> {
        this.target = target
        return flow { repeat(frameCount) { emit(AudioFrame(ShortArray(1600), 16_000, it * 100L)) } }
    }
    override suspend fun pause() = Unit
    override suspend fun resume() = Unit
    override suspend fun stop() = RecordingInfo(target!!.id, frameCount * 100L, frameCount * 1600L, target!!.outputUri)
}
