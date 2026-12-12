package com.assistant.residency

import android.content.ComponentCallbacks2
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ManagedEngine
import com.assistant.domain.residency.MemoryPressure
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.ModelResolver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ResidencyLifecycleTest {

    private class LoadedEngine(override val role: ModelRole) : ManagedEngine {
        override var isLoaded = true
        override val loadedModel: InstalledModel? = null
        override suspend fun load(model: InstalledModel): LoadResult = error("not used")
        override suspend fun unload() { isLoaded = false }
    }

    private val noModels = object : ModelResolver {
        override suspend fun getActiveModel(role: ModelRole): InstalledModel? = null
    }

    private fun TestScope.fixture(): Triple<LoadedEngine, ResidencyLifecycle, ModelResidencyManager> {
        val engine = LoadedEngine(ModelRole.CHAT)
        val manager = ModelResidencyManager(
            deviceProfile = DeviceProfile(totalRamMb = 8192),
            modelResolver = noModels,
            engines = mapOf(ModelRole.CHAT to engine),
            idleTimeoutMs = IDLE_MS,
            clock = { currentTime },
        )
        return Triple(engine, ResidencyLifecycle(manager, this, checkIntervalMs = CHECK_MS), manager)
    }

    @Test
    fun `model is unloaded once the app has been backgrounded for the idle timeout`() = runTest {
        val (engine, lifecycle) = fixture()
        lifecycle.onAppBackgrounded()
        runCurrent()

        advanceTimeBy(IDLE_MS - 1)
        assertTrue("still warm before the timeout", engine.isLoaded)

        advanceTimeBy(CHECK_MS + 1)
        assertFalse("unloaded after the timeout", engine.isLoaded)
        lifecycle.onAppForegrounded()
    }

    @Test
    fun `returning to the app keeps the model and stops the timer`() = runTest {
        val (engine, lifecycle) = fixture()
        lifecycle.onAppBackgrounded()
        runCurrent()
        advanceTimeBy(IDLE_MS / 2)

        lifecycle.onAppForegrounded()
        advanceTimeBy(IDLE_MS * 2)

        assertTrue(engine.isLoaded)
    }

    @Test
    fun `memory pressure unloads an unleased model immediately`() = runTest {
        val (engine, lifecycle) = fixture()
        lifecycle.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        runCurrent()
        assertFalse(engine.isLoaded)
    }

    @Test
    fun `ui hidden is not memory pressure`() = runTest {
        val (engine, lifecycle) = fixture()
        lifecycle.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        runCurrent()
        assertTrue(engine.isLoaded)
    }

    @Test
    fun `trim levels map to pressure`() {
        assertEquals(MemoryPressure.RUNNING_LOW, ResidencyLifecycle.pressureFor(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertEquals(MemoryPressure.CRITICAL, ResidencyLifecycle.pressureFor(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertEquals(MemoryPressure.NORMAL, ResidencyLifecycle.pressureFor(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertEquals(MemoryPressure.RUNNING_LOW, ResidencyLifecycle.pressureFor(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertEquals(MemoryPressure.CRITICAL, ResidencyLifecycle.pressureFor(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }

    private companion object {
        const val IDLE_MS = 5 * 60 * 1000L
        const val CHECK_MS = 30_000L
    }
}
