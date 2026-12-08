package com.assistant.engine.llm

import com.assistant.domain.common.AppDispatchers
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.ChatRole
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DeviceLlmEngineTest {

    private val testModelPath = "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm"

    @Test
    fun testLlmEngineLifecycleStreamingAndCancellation() = runBlocking {
        val modelFile = File(testModelPath)
        assertTrue("Test model file must exist on device at $testModelPath", modelFile.exists())

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val llmEngine = LiteRtLmEngine(context, dispatchers = AppDispatchers.platform())

        assertEquals(EngineState.Unloaded, llmEngine.state.value)

        val installedModel = InstalledModel(
            id = "gemma-4-e2b-it-litertlm",
            role = ModelRole.CHAT,
            runtime = "litertlm",
            displayName = "Gemma 4 E2B Instruct",
            fileName = "gemma-4-E2B-it.litertlm",
            path = testModelPath,
            sizeBytes = modelFile.length(),
            sha256 = "dummy_sha256",
            status = ModelStatus.INSTALLED,
            license = "Gemma Terms of Use"
        )

        // 1. Test Load
        val loadResult = llmEngine.load(
            installedModel,
            LlmConfig(contextTokens = 2048, threads = 4, gpuLayers = 0)
        )
        assertTrue("LoadResult must be Success", loadResult is LoadResult.Success)
        assertEquals(EngineState.Ready("gemma-4-e2b-it-litertlm"), llmEngine.state.value)

        // 2. Test Streaming Generation
        val request = GenerationRequest(
            messages = listOf(
                ChatMessage(ChatRole.USER, "What is 2 + 2? Respond with just the single number.")
            ),
            sampling = Sampling(temperature = 0.1f),
            maxTokens = 15
        )

        val tokens = mutableListOf<String>()
        llmEngine.generate(request).collect { token ->
            if (token.text.isNotEmpty()) {
                tokens.add(token.text)
            }
        }

        assertTrue("Generated tokens must not be empty", tokens.isNotEmpty())
        val fullReply = tokens.joinToString("")
        android.util.Log.i("DeviceLlmEngineTest", "Generated answer: $fullReply")
        assertTrue("Answer should contain '4'", fullReply.contains("4"))
        assertEquals(EngineState.Ready("gemma-4-e2b-it-litertlm"), llmEngine.state.value)

        // 3. Test Mid-Generation Cancellation
        val longRequest = GenerationRequest(
            messages = listOf(
                ChatMessage(ChatRole.USER, "Count slowly from 1 to 100 with explanations for each number.")
            ),
            maxTokens = 100
        )

        var cancelRequestedTime = 0L
        var cancelFinishedTime = 0L
        val collectedCount = java.util.concurrent.atomic.AtomicInteger(0)

        val job = launch {
            try {
                llmEngine.generate(longRequest).collect { token ->
                    val count = collectedCount.incrementAndGet()
                    if (count >= 3) {
                        cancelRequestedTime = System.currentTimeMillis()
                        throw CancellationException("Test cancellation requested")
                    }
                }
            } catch (e: CancellationException) {
                // Expected cancellation
            }
        }
        job.join()
        cancelFinishedTime = System.currentTimeMillis()
        val cancelDuration = cancelFinishedTime - cancelRequestedTime

        assertTrue("Should have collected at least 3 tokens", collectedCount.get() >= 3)
        // Halts within 1 second per ARCHITECTURE.md targets
        assertTrue("Cancellation should halt collection swiftly ($cancelDuration ms)", cancelDuration < 1000)
        assertEquals(EngineState.Ready("gemma-4-e2b-it-litertlm"), llmEngine.state.value)

        // 4. Test Unload
        llmEngine.unload()
        assertEquals(EngineState.Unloaded, llmEngine.state.value)
    }
}
