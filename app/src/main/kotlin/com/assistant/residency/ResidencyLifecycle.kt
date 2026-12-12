package com.assistant.residency

import android.content.ComponentCallbacks2
import com.assistant.domain.residency.MemoryPressure
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Tells [ModelResidencyManager] what the app is doing, so a warm model is released after the app
 * has been in the background for the idle timeout, or when Android reports memory pressure
 * (ARCHITECTURE.md section 4, rule 3). The manager owns the rules; this class only reports events
 * and runs the timer the manager does not have.
 */
class ResidencyLifecycle(
    private val residencyManager: ModelResidencyManager,
    private val scope: CoroutineScope,
    private val checkIntervalMs: Long = DEFAULT_CHECK_INTERVAL_MS,
) {
    private var idleCheckJob: Job? = null

    init {
        require(checkIntervalMs > 0) { "checkIntervalMs must be positive" }
    }

    /** The last visible screen was hidden. Starts re-checking until the app returns. */
    fun onAppBackgrounded() {
        idleCheckJob?.cancel()
        idleCheckJob = scope.launch {
            residencyManager.onAppBackgrounded()
            while (isActive) {
                delay(checkIntervalMs)
                residencyManager.checkIdleTimeout()
            }
        }
    }

    /** A screen became visible again. Stops the timer; the model stays warm. */
    fun onAppForegrounded() {
        idleCheckJob?.cancel()
        idleCheckJob = null
        scope.launch { residencyManager.onAppForegrounded() }
    }

    /** Forwards an Android `onTrimMemory` level. Levels that are not memory pressure are ignored. */
    fun onTrimMemory(level: Int) {
        val pressure = pressureFor(level)
        if (pressure == MemoryPressure.NORMAL) return
        scope.launch { residencyManager.onTrimMemory(pressure) }
    }

    companion object {
        const val DEFAULT_CHECK_INTERVAL_MS = 30_000L

        fun pressureFor(level: Int): MemoryPressure = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> MemoryPressure.CRITICAL
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> MemoryPressure.RUNNING_LOW
            // TRIM_MEMORY_UI_HIDDEN (20) means the UI is hidden, not that memory is short.
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> MemoryPressure.NORMAL
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> MemoryPressure.CRITICAL
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> MemoryPressure.RUNNING_LOW
            else -> MemoryPressure.NORMAL
        }
    }
}
