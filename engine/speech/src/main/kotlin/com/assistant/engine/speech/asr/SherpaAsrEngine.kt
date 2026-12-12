package com.assistant.engine.speech.asr

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.common.DevicePowerState
import com.assistant.domain.common.cpuThreadsFor
import com.assistant.domain.speech.SpeechAudio
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ManagedEngine
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AsrResult
import com.assistant.domain.speech.AsrWord
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SherpaAsrEngine @Inject constructor(
    dispatchers: AppDispatchers,
    private val power: DevicePowerState = DevicePowerState.Unconstrained
) : AsrEngine, ManagedEngine {

    private companion object {
        const val ASR_THREADS = 4
    }

    private val dispatcher: CoroutineDispatcher = dispatchers.newNativeEngineDispatcher()
    private val mutex = Mutex()

    private var recognizer: OfflineRecognizer? = null
    private var currentModel: InstalledModel? = null

    private var _capabilities = AsrCapabilities(
        wordTimestamps = false,
        confidence = false,
        punctuation = true,
        keepsFillers = false
    )

    override val capabilities: AsrCapabilities
        get() = _capabilities

    override val role: ModelRole
        get() = ModelRole.ASR

    override val isLoaded: Boolean
        get() = recognizer != null

    override val loadedModel: InstalledModel?
        get() = currentModel

    override suspend fun load(model: InstalledModel): LoadResult = withContext(dispatcher) {
        mutex.withLock {
            try {
                if (recognizer != null && currentModel?.id == model.id) {
                    return@withContext LoadResult.Success(model.id)
                }

                recognizer?.release()
                recognizer = null
                currentModel = null

                val targetDir = File(model.path).let { if (it.isDirectory) it else it.parentFile ?: it }
                if (!targetDir.exists()) {
                    return@withContext LoadResult.Failed("Model directory does not exist: ${targetDir.absolutePath}")
                }

                val allFiles = targetDir.listFiles()?.toList() ?: emptyList()

                // Check for Whisper model
                val whisperEncoder = allFiles.firstOrNull { it.name.contains("encoder") && it.name.endsWith(".onnx") }
                val whisperDecoder = allFiles.firstOrNull { it.name.contains("decoder") && it.name.endsWith(".onnx") }
                val whisperTokens = allFiles.firstOrNull { it.name.contains("tokens") && it.name.endsWith(".txt") }

                // Check for Transducer (Zipformer) model
                val transducerJoiner = allFiles.firstOrNull { it.name.contains("joiner") && it.name.endsWith(".onnx") }

                if (whisperEncoder != null && whisperDecoder != null && whisperTokens != null && transducerJoiner == null) {
                    val whisperConfig = OfflineWhisperModelConfig.builder()
                        .setEncoder(whisperEncoder.absolutePath)
                        .setDecoder(whisperDecoder.absolutePath)
                        .setLanguage("en")
                        .setTask("transcribe")
                        .build()

                    val modelConfig = OfflineModelConfig.builder()
                        .setWhisper(whisperConfig)
                        .setTokens(whisperTokens.absolutePath)
                        .setNumThreads(cpuThreadsFor(ASR_THREADS, power))
                        .build()

                    val recConfig = OfflineRecognizerConfig.builder()
                        .setOfflineModelConfig(modelConfig)
                        .build()

                    recognizer = OfflineRecognizer(recConfig)
                    _capabilities = AsrCapabilities(
                        wordTimestamps = false,
                        confidence = false,
                        punctuation = true,
                        keepsFillers = false
                    )
                    currentModel = model
                    return@withContext LoadResult.Success(model.id)
                } else if (whisperEncoder != null && whisperDecoder != null && transducerJoiner != null && whisperTokens != null) {
                    val transducerConfig = OfflineTransducerModelConfig.builder()
                        .setEncoder(whisperEncoder.absolutePath)
                        .setDecoder(whisperDecoder.absolutePath)
                        .setJoiner(transducerJoiner.absolutePath)
                        .build()

                    val modelConfig = OfflineModelConfig.builder()
                        .setTransducer(transducerConfig)
                        .setTokens(whisperTokens.absolutePath)
                        .setNumThreads(cpuThreadsFor(ASR_THREADS, power))
                        .build()

                    val recConfig = OfflineRecognizerConfig.builder()
                        .setOfflineModelConfig(modelConfig)
                        .build()

                    recognizer = OfflineRecognizer(recConfig)
                    _capabilities = AsrCapabilities(
                        wordTimestamps = true,
                        confidence = true,
                        punctuation = false,
                        keepsFillers = true
                    )
                    currentModel = model
                    return@withContext LoadResult.Success(model.id)
                } else {
                    return@withContext LoadResult.Failed(
                        "Directory ${targetDir.absolutePath} does not contain valid Whisper or Zipformer ONNX files"
                    )
                }
            } catch (e: Throwable) {
                return@withContext LoadResult.Failed("Sherpa ASR load failed: ${e.message}")
            }
        }
    }

    override suspend fun transcribe(pcm: ShortArray, offsetMs: Long): AsrResult = withContext(dispatcher) {
        mutex.withLock {
            val rec = recognizer
                ?: throw IllegalStateException("Sherpa ASR engine is not loaded. Call load() first.")

            val floatSamples = FloatArray(pcm.size) { i -> pcm[i] / 32768.0f }
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(floatSamples, SpeechAudio.SAMPLE_RATE_HZ)
                rec.decode(stream)
                val res = rec.getResult(stream)

                val durationMs = SpeechAudio.durationMs(pcm.size.toLong())
                val text = res.text?.trim() ?: ""
                val words = mutableListOf<AsrWord>()

                val tokens = res.tokens
                val timestamps = res.timestamps

                if (tokens != null && timestamps != null && tokens.isNotEmpty() && tokens.size == timestamps.size) {
                    for (i in tokens.indices) {
                        val tok = tokens[i].trim()
                        if (tok.isNotEmpty()) {
                            val start = offsetMs + (timestamps[i] * 1000.0f).toLong()
                            val end = if (i + 1 < timestamps.size) {
                                offsetMs + (timestamps[i + 1] * 1000.0f).toLong()
                            } else {
                                start + 250L
                            }
                            words.add(AsrWord(word = tok, startMs = start, endMs = end))
                        }
                    }
                } else if (text.isNotEmpty()) {
                    val splitWords = text.split(Regex("\\s+")).filter { it.isNotBlank() }
                    val wordDuration = if (splitWords.isNotEmpty()) durationMs / splitWords.size else 0L
                    splitWords.forEachIndexed { index, w ->
                        val wStart = offsetMs + (index * wordDuration)
                        val wEnd = offsetMs + ((index + 1) * wordDuration)
                        words.add(AsrWord(word = w, startMs = wStart, endMs = wEnd))
                    }
                }

                AsrResult(text = text, words = words)
            } finally {
                stream.release()
            }
        }
    }

    override suspend fun unload(): Unit {
        withContext(dispatcher) {
            mutex.withLock {
                try {
                    recognizer?.release()
                } catch (ignored: Throwable) {
                } finally {
                    recognizer = null
                    currentModel = null
                }
            }
        }
    }
}
