package com.assistant.engine.speech.align

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.speech.SpeechAudio
import kotlinx.coroutines.CancellationException
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.speech.AlignedInterval
import com.assistant.domain.speech.ForcedAlignment
import com.assistant.domain.speech.ForcedAlignmentEngine
import com.k2fsa.sherpa.onnx.ForcedAligner
import com.k2fsa.sherpa.onnx.ForcedAlignerConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * sherpa-onnx forced alignment (Kaldi GMM, MFA English model; P2.2 Task 4, decision 47).
 *
 * The model folder must hold `meta.json`, `final.alimdl`, `tree`, `lda.mat` and `lexicon.txt`
 * (installed from the catalog archive, decision 48). Alignment failures return
 * [ForcedAlignment.EMPTY], so callers fall back to estimated times.
 */
@Singleton
class SherpaForcedAligner @Inject constructor(
    dispatchers: AppDispatchers
) : ForcedAlignmentEngine {

    private val dispatcher: CoroutineDispatcher = dispatchers.newNativeEngineDispatcher()
    private val mutex = Mutex()
    private var aligner: ForcedAligner? = null
    private var loadedId: String? = null

    override val isLoaded: Boolean get() = aligner != null

    override suspend fun load(model: InstalledModel): LoadResult = withContext(dispatcher) {
        mutex.withLock {
            if (aligner != null && loadedId == model.id) return@withContext LoadResult.Success(model.id)
            aligner?.release()
            aligner = null
            loadedId = null

            val dir = File(model.path)
            val lexicon = File(dir, "lexicon.txt")
            val required = listOf("meta.json", "final.alimdl", "tree", "lexicon.txt")
            val missing = required.filterNot { File(dir, it).isFile }
            if (!dir.isDirectory || missing.isNotEmpty()) {
                return@withContext LoadResult.Failed("Speech timing model is incomplete: missing ${missing.joinToString()}")
            }
            try {
                val config = ForcedAlignerConfig().apply {
                    modelDir = dir.absolutePath
                    this.lexicon = lexicon.absolutePath
                }
                aligner = ForcedAligner(config)
                loadedId = model.id
                LoadResult.Success(model.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LoadResult.Failed("Speech timing model could not be loaded: ${e.message}")
            }
        }
    }

    override suspend fun align(pcm: ShortArray, offsetMs: Long, transcript: String): ForcedAlignment =
        withContext(dispatcher) {
            mutex.withLock {
                val a = aligner ?: return@withContext ForcedAlignment.EMPTY
                // The lexicon is lower case; punctuation is ignored by the aligner.
                val text = transcript.lowercase().trim()
                if (text.isEmpty() || pcm.isEmpty()) return@withContext ForcedAlignment.EMPTY
                val stream = a.createStream()
                try {
                    stream.acceptWaveform(FloatArray(pcm.size) { i -> pcm[i] / 32768.0f }, SpeechAudio.SAMPLE_RATE_HZ)
                    val result = a.compute(stream, text)
                    val tiers = result.tiers.associateBy { it.name }
                    fun tier(name: String) = tiers[name]?.intervals.orEmpty().map {
                        AlignedInterval(
                            text = it.text,
                            startMs = offsetMs + (it.start * 1000f).toLong(),
                            endMs = offsetMs + (it.end * 1000f).toLong()
                        )
                    }
                    ForcedAlignment(words = tier("words"), phones = tier("phones"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ForcedAlignment.EMPTY
                } finally {
                    stream.release()
                }
            }
        }

    override suspend fun unload() {
        withContext(dispatcher) {
            mutex.withLock {
                aligner?.release()
                aligner = null
                loadedId = null
            }
        }
    }
}
