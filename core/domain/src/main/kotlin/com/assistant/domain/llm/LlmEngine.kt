package com.assistant.domain.llm

import com.assistant.domain.model.InstalledModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LlmEngine {
    suspend fun load(model: InstalledModel, config: LlmConfig = LlmConfig()): LoadResult
    fun generate(request: GenerationRequest): Flow<Token>
    suspend fun unload()
    val state: StateFlow<EngineState>
}

data class LlmConfig(
    // ponytail: 4096 wasn't enough room for prompt + a ~10-dimension evaluation JSON report;
    // raised to 8192 after the M5 golden-set run showed every item truncating mid-JSON.
    val contextTokens: Int = 8192,
    val threads: Int = 4,
    val gpuLayers: Int = 0
)

data class GenerationRequest(
    val messages: List<ChatMessage>,
    val sampling: Sampling = Sampling(),
    val maxTokens: Int = 1024,
    val jsonSchema: String? = null
)

data class ChatMessage(
    val role: ChatRole,
    val content: String
)

enum class ChatRole {
    SYSTEM,
    USER,
    ASSISTANT
}

data class Sampling(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val repeatPenalty: Float = 1.1f,
    val seed: Long? = null
) {
    /**
     * The sampling stored with an assessment for provenance (S8). The keys and their order are the
     * ones every stored record already uses; do not change them without a migration of old records.
     */
    fun toProvenanceJson(): String =
        "{\"temperature\":$temperature,\"top_p\":$topP,\"repeat_penalty\":$repeatPenalty}"
}

data class Token(
    val text: String,
    val index: Int,
    val isFinished: Boolean = false
)

sealed interface EngineState {
    data object Unloaded : EngineState
    data object Loading : EngineState
    data class Ready(val modelId: String) : EngineState
    data class Generating(val modelId: String) : EngineState
    data class Failed(val reason: String) : EngineState
}

sealed interface LoadResult {
    data class Success(val modelId: String) : LoadResult
    data class Failed(val reason: String) : LoadResult
}

interface EmbeddingEngine {
    suspend fun load(model: InstalledModel): LoadResult
    suspend fun embed(texts: List<String>): List<FloatArray>
    suspend fun unload()
    val dimensions: Int
}
