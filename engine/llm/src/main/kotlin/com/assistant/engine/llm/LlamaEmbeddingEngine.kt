package com.assistant.engine.llm

import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ManagedEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** bge-small-en-v1.5's trained max sequence length (M1 spike, docs/MODELS.md); chunks target ~350 tokens. */
private const val EMBEDDING_CONTEXT_TOKENS = 512

@Singleton
class LlamaEmbeddingEngine @Inject constructor(
    private val nativeEngine: LlamaEmbeddingNativeEngine
) : EmbeddingEngine, ManagedEngine {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val mutex = Mutex()

    private var currentModel: InstalledModel? = null
    private var loadedDimensions: Int = 0

    override val role: ModelRole = ModelRole.EMBEDDING
    override val isLoaded: Boolean get() = currentModel != null
    override val loadedModel: InstalledModel? get() = currentModel
    override val dimensions: Int get() = loadedDimensions

    override suspend fun load(model: InstalledModel): LoadResult = withContext(dispatcher) {
        mutex.withLock {
            val file = File(model.path)
            if (!file.exists() || !file.canRead()) {
                return@withContext LoadResult.Failed("Model file not found or not readable: ${model.path}")
            }

            nativeEngine.ensureInitialized()
            val code = nativeEngine.nativeLoadModel(model.path, EMBEDDING_CONTEXT_TOKENS)
            if (code != 0) {
                return@withContext LoadResult.Failed("nativeLoadModel failed with error code $code")
            }

            currentModel = model
            loadedDimensions = nativeEngine.nativeDimensions()
            LoadResult.Success(model.id)
        }
    }

    override suspend fun embed(texts: List<String>): List<FloatArray> = withContext(dispatcher) {
        mutex.withLock {
            check(currentModel != null) { "Cannot embed before a model is loaded" }
            texts.map { text ->
                nativeEngine.nativeEmbedText(text)
                    ?: throw IllegalStateException("Native embedding failed for text of length ${text.length}")
            }
        }
    }

    override suspend fun unload(): Unit = withContext(dispatcher) {
        mutex.withLock {
            nativeEngine.nativeUnload()
            currentModel = null
            loadedDimensions = 0
        }
    }
}
