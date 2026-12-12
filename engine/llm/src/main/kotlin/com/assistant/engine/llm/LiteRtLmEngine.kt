package com.assistant.engine.llm

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import com.assistant.domain.llm.ChatRole
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.common.DevicePowerState
import com.assistant.domain.common.cpuThreadsFor
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Token
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ManagedEngine
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CPU-backend LiteRT-LM engine (M-TOOLCHAIN). GPU is not used: it silently drops the
 * JSON-schema response-format constraint instead of honoring it (confirmed on-device,
 * PROGRESS.md 2026-11-20) — using it would mean evaluation calls stop actually validating
 * against the rubric schema while looking like they succeeded.
 *
 * Each [generate] call creates a fresh [Conversation] and closes it afterward, matching
 * the previous llama.cpp engine's behavior of clearing KV-cache state on every call rather
 * than persisting a session across calls.
 */
@Singleton
class LiteRtLmEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    dispatchers: AppDispatchers,
    private val power: DevicePowerState = DevicePowerState.Unconstrained
) : LlmEngine, ManagedEngine {

    override val role: ModelRole
        get() = currentModel?.role ?: ModelRole.CHAT

    override val isLoaded: Boolean
        get() = _state.value is EngineState.Ready || _state.value is EngineState.Generating

    override val loadedModel: InstalledModel?
        get() = currentModel

    override suspend fun load(model: InstalledModel): LoadResult = load(model, LlmConfig())

    private val dispatcher: CoroutineDispatcher = dispatchers.newNativeEngineDispatcher()
    private val mutex = Mutex()

    private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private var currentModel: InstalledModel? = null
    private var engine: Engine? = null

    override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult = withContext(dispatcher) {
        mutex.withLock {
            _state.value = EngineState.Loading
            try {
                val file = File(model.path)
                if (!file.exists() || !file.canRead()) {
                    val err = "Model file not found or not readable: ${model.path}"
                    _state.value = EngineState.Failed(err)
                    return@withContext LoadResult.Failed(err)
                }

                val newEngine = Engine(
                    EngineConfig(
                        modelPath = model.path,
                        backend = Backend.CPU(threadCount = cpuThreadsFor(config.threads, power)),
                        maxNumTokens = config.contextTokens,
                        cacheDir = context.cacheDir.path
                    )
                )
                newEngine.initialize()

                engine?.close()
                engine = newEngine
                currentModel = model
                _state.value = EngineState.Ready(model.id)
                LoadResult.Success(model.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = e.message ?: "Unknown error loading model"
                _state.value = EngineState.Failed(err)
                LoadResult.Failed(err)
            }
        }
    }

    override fun generate(request: GenerationRequest): Flow<Token> = flow {
        // The whole reply holds the engine lock, so load/unload (including a smoke test)
        // cannot close the native engine while a conversation streams, and two replies
        // cannot both pass the Ready check (PRAGMA_FINDINGS F1).
        mutex.withLock {
            val model = currentModel
            val activeEngine = engine
            check(model != null && activeEngine != null && _state.value is EngineState.Ready) {
                "Cannot generate when engine state is ${_state.value}"
            }

            val modelId = model.id
            _state.value = EngineState.Generating(modelId)
            var conversation: Conversation? = null
            try {
                // Message mapping and conversation setup sit inside the try so a failure
                // there still restores Ready (F2).
                val systemMessage = request.messages.firstOrNull { it.role == ChatRole.SYSTEM }
                val finalMessage = request.messages.last()
                val initialMessages = request.messages
                    .filter { it !== systemMessage && it !== finalMessage }
                    .map(::toLiteRtMessage)

                val activeConversation = activeEngine.createConversation(
                    ConversationConfig(
                        systemInstruction = systemMessage?.let { Contents.of(it.content) },
                        initialMessages = initialMessages,
                        samplerConfig = SamplerConfig(
                            topK = request.sampling.topK,
                            topP = request.sampling.topP.toDouble(),
                            temperature = request.sampling.temperature.toDouble(),
                            // LiteRT-LM's SamplerConfig.seed is a literal PRNG seed with no documented
                            // "randomize" sentinel (unlike llama.cpp's seed=-1 convention the old engine
                            // relied on) — defaulting to a fixed value here made every call without an
                            // explicit seed byte-for-byte reproducible instead of naturally varying.
                            // Generate a fresh seed per call to restore that variability.
                            seed = request.sampling.seed?.toInt() ?: kotlin.random.Random.nextInt()
                        ),
                        enableResponseFormat = request.jsonSchema != null,
                        maxOutputToken = request.maxTokens
                    )
                )
                conversation = activeConversation

                var tokenIndex = 0
                activeConversation.sendMessageAsync(
                    message = toLiteRtMessage(finalMessage),
                    repetitionPenaltyConfig = RepetitionPenaltyConfig(repetitionPenalty = request.sampling.repeatPenalty),
                    maxOutputToken = request.maxTokens,
                    responseFormat = request.jsonSchema?.let { ResponseFormat.json(it) }
                ).collect { message ->
                    val text = message.toString()
                    if (text.isNotEmpty()) {
                        emit(Token(text = text, index = tokenIndex, isFinished = false))
                        tokenIndex++
                    }
                }
                emit(Token(text = "", index = tokenIndex, isFinished = true))
            } catch (e: CancellationException) {
                conversation?.cancelProcess()
                throw e
            } finally {
                conversation?.close()
                if (_state.value is EngineState.Generating) {
                    _state.value = EngineState.Ready(modelId)
                }
            }
        }
    }.flowOn(dispatcher)

    override suspend fun unload(): Unit = withContext(dispatcher) {
        mutex.withLock {
            engine?.close()
            engine = null
            currentModel = null
            _state.value = EngineState.Unloaded
        }
    }

    private fun toLiteRtMessage(chatMessage: com.assistant.domain.llm.ChatMessage): Message = when (chatMessage.role) {
        ChatRole.SYSTEM -> Message.system(chatMessage.content)
        ChatRole.USER -> Message.user(chatMessage.content)
        ChatRole.ASSISTANT -> Message.model(chatMessage.content)
    }
}
