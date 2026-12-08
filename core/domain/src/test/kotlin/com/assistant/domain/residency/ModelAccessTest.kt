package com.assistant.domain.residency

import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Token
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelAccessTest {

    private fun model(id: String) = InstalledModel(
        id = id, role = ModelRole.CHAT, runtime = "litertlm", displayName = id, fileName = id,
        path = "/$id", sizeBytes = 1, sha256 = "", status = ModelStatus.INSTALLED, license = "x"
    )

    private class CountingEngine(private val failWith: String? = null) : LlmEngine {
        var loads = 0
        override val state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            loads++
            if (failWith != null) return LoadResult.Failed(failWith)
            state.value = EngineState.Ready(model.id)
            return LoadResult.Success(model.id)
        }
        override fun generate(request: GenerationRequest): Flow<Token> = emptyFlow()
        override suspend fun unload() = Unit
    }

    @Test
    fun withoutAManagerTheBlockRunsDirectlyAndANullResultIsKept() = runTest {
        var runs = 0
        val manager: ModelResidencyManager? = null
        val result: String? = manager.runWith(model("a")) { runs++; null }
        assertNull(result)
        assertEquals(1, runs)
    }

    @Test
    fun loadIfNotReadyLoadsOnceAndSkipsAModelAlreadyHeld() = runTest {
        val engine = CountingEngine()
        assertNull(engine.loadIfNotReady(model("a")))
        assertNull(engine.loadIfNotReady(model("a")))
        assertEquals(1, engine.loads)
    }

    @Test
    fun loadIfNotReadyReturnsTheFailureReason() = runTest {
        assertEquals("no memory", CountingEngine(failWith = "no memory").loadIfNotReady(model("a")))
    }
}
