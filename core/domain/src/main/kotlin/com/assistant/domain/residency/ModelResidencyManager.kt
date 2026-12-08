package com.assistant.domain.residency

import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

data class DeviceProfile(
    val totalRamMb: Int
) {
    val allowsChatAndAsrCoexistence: Boolean
        get() = totalRamMb >= 12288 // 12 GB RAM threshold (ARCHITECTURE.md section 4)
}

enum class MemoryPressure {
    NORMAL,
    RUNNING_LOW,
    CRITICAL
}

interface ManagedEngine {
    val role: ModelRole
    val isLoaded: Boolean
    val loadedModel: InstalledModel?
    suspend fun load(model: InstalledModel): LoadResult
    suspend fun unload()
}

interface ModelResolver {
    suspend fun getActiveModel(role: ModelRole): InstalledModel?
}

class ModelResidencyManager(
    val deviceProfile: DeviceProfile,
    private val modelResolver: ModelResolver,
    private val engines: Map<ModelRole, ManagedEngine>,
    private val idleTimeoutMs: Long = 5 * 60 * 1000L, // 5 minutes
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()
    /** Bumped on every lease release so waiting acquirers re-check for conflicts. */
    private val releaseCount = MutableStateFlow(0L)
    private val activeLeases = mutableMapOf<ModelRole, Int>()
    private val lastReleasedTimeMs = mutableMapOf<ModelRole, Long>()
    private var isBackgrounded: Boolean = false
    private var backgroundedTimestampMs: Long = 0L

    companion object {
        const val HEAVY_EMBEDDING_THRESHOLD_BYTES = 150L * 1024L * 1024L // 150 MB

        fun isHeavy(model: InstalledModel): Boolean {
            return when (model.role) {
                // The aligner is heavy so it is never resident with Whisper (decision 47).
                ModelRole.CHAT, ModelRole.CHAT_FALLBACK, ModelRole.ASR, ModelRole.ASR_ALIGNER -> true
                ModelRole.EMBEDDING -> model.sizeBytes > HEAVY_EMBEDDING_THRESHOLD_BYTES
                ModelRole.VAD, ModelRole.TTS -> false
            }
        }
    }

    fun isLoaded(role: ModelRole): Boolean {
        return engines[role]?.isLoaded == true
    }

    fun getLoadedModel(role: ModelRole): InstalledModel? {
        return engines[role]?.loadedModel
    }

    fun getActiveLeaseCount(role: ModelRole): Int {
        return activeLeases[role] ?: 0
    }

    suspend fun <T> withModel(role: ModelRole, block: suspend () -> T): T {
        val model = modelResolver.getActiveModel(role)
            ?: throw IllegalStateException("No active installed model found for role $role")
        return withModel(model, block)
    }

    /**
     * Runs [block] with [model] loaded. A heavy model that conflicts with a loaded model
     * holding an active lease waits until that lease is released (PRAGMA_FINDINGS F16).
     * The one exception is a coroutine that itself holds the conflicting lease: waiting
     * would never end, so that still throws [IllegalStateException].
     */
    suspend fun <T> withModel(model: InstalledModel, block: suspend () -> T): T {
        val role = model.role
        val engine = engines[role]
            ?: throw IllegalStateException("No engine registered for role $role")
        val heldByCaller = currentCoroutineContext()[HeldLeases]?.roles.orEmpty()

        while (true) {
            val seenReleases = releaseCount.value
            val acquired = mutex.withLock {
                val blocking = leasedConflicts(model)
                if (blocking.isNotEmpty()) {
                    if (blocking.any { it in heldByCaller }) {
                        throw IllegalStateException(
                            "Cannot acquire lease for ${model.role}: this caller holds a conflicting lease on $blocking"
                        )
                    }
                    return@withLock false
                }
                unloadConflictingModels(model)

                if (!engine.isLoaded || engine.loadedModel?.id != model.id) {
                    if (engine.isLoaded) {
                        engine.unload()
                    }
                    val result = engine.load(model)
                    if (result is LoadResult.Failed) {
                        throw IllegalStateException("Failed to load model ${model.id}: ${result.reason}")
                    }
                }

                activeLeases[role] = (activeLeases[role] ?: 0) + 1
                true
            }
            if (acquired) break
            releaseCount.first { it != seenReleases }
        }

        return try {
            withContext(HeldLeases(heldByCaller + role)) { block() }
        } finally {
            mutex.withLock {
                val current = (activeLeases[role] ?: 1) - 1
                if (current <= 0) {
                    activeLeases.remove(role)
                    lastReleasedTimeMs[role] = clock()
                } else {
                    activeLeases[role] = current
                }
                releaseCount.value++
            }
        }
    }

    /** Roles of loaded models that conflict with [targetModel] and are leased now. Call under [mutex]. */
    private fun leasedConflicts(targetModel: InstalledModel): Set<ModelRole> {
        val targetIsHeavy = isHeavy(targetModel)
        return engines.filter { (role, engine) ->
            val loadedModel = engine.loadedModel
            engine.isLoaded && loadedModel != null && (activeLeases[role] ?: 0) > 0 &&
                hasConflict(targetModel, targetIsHeavy, loadedModel, isHeavy(loadedModel))
        }.keys
    }

    /** Unloads idle loaded models that conflict with [targetModel]. Call under [mutex] after [leasedConflicts]. */
    private suspend fun unloadConflictingModels(targetModel: InstalledModel) {
        val targetIsHeavy = isHeavy(targetModel)

        for ((role, engine) in engines) {
            if (!engine.isLoaded) continue
            val loadedModel = engine.loadedModel ?: continue

            val conflict = hasConflict(
                targetModel = targetModel,
                targetIsHeavy = targetIsHeavy,
                loadedModel = loadedModel,
                loadedIsHeavy = isHeavy(loadedModel)
            )

            if (conflict) {
                engine.unload()
                lastReleasedTimeMs.remove(role)
            }
        }
    }

    /** The roles whose leases the current coroutine holds. */
    private class HeldLeases(val roles: Set<ModelRole>) : AbstractCoroutineContextElement(HeldLeases) {
        companion object Key : CoroutineContext.Key<HeldLeases>
    }

    private fun hasConflict(
        targetModel: InstalledModel,
        targetIsHeavy: Boolean,
        loadedModel: InstalledModel,
        loadedIsHeavy: Boolean
    ): Boolean {
        // Same engine/role always conflicts if different model ID
        if (targetModel.role == loadedModel.role && targetModel.id != loadedModel.id) {
            return true
        }

        // Neither or only one is heavy -> no residency conflict
        if (!targetIsHeavy || !loadedIsHeavy) {
            return false
        }

        // Both are heavy:
        val isTargetChat = targetModel.role == ModelRole.CHAT || targetModel.role == ModelRole.CHAT_FALLBACK
        val isLoadedChat = loadedModel.role == ModelRole.CHAT || loadedModel.role == ModelRole.CHAT_FALLBACK
        val isTargetAsr = targetModel.role == ModelRole.ASR
        val isLoadedAsr = loadedModel.role == ModelRole.ASR

        val isChatAndAsrPair = (isTargetChat && isLoadedAsr) || (isTargetAsr && isLoadedChat)

        if (deviceProfile.allowsChatAndAsrCoexistence && isChatAndAsrPair) {
            // 12 GB RAM relaxation rule: ASR and Chat LLM can coexist
            return false
        }

        return true
    }

    suspend fun onTrimMemory(pressure: MemoryPressure) {
        if (pressure == MemoryPressure.NORMAL) return

        mutex.withLock {
            for ((role, engine) in engines) {
                if (engine.isLoaded && (activeLeases[role] ?: 0) == 0) {
                    engine.unload()
                    lastReleasedTimeMs.remove(role)
                }
            }
        }
    }

    suspend fun onAppBackgrounded(now: Long = clock()) {
        mutex.withLock {
            isBackgrounded = true
            backgroundedTimestampMs = now
        }
    }

    suspend fun onAppForegrounded() {
        mutex.withLock {
            isBackgrounded = false
        }
    }

    suspend fun checkIdleTimeout(now: Long = clock()) {
        mutex.withLock {
            for ((role, engine) in engines) {
                if (!engine.isLoaded) continue
                if ((activeLeases[role] ?: 0) > 0) continue

                val releasedAt = lastReleasedTimeMs[role] ?: 0L
                val timeSinceRelease = now - releasedAt

                val shouldUnloadBackground = isBackgrounded && (now - backgroundedTimestampMs >= idleTimeoutMs)
                val shouldUnloadIdle = releasedAt > 0L && timeSinceRelease >= idleTimeoutMs

                if (shouldUnloadBackground || shouldUnloadIdle) {
                    engine.unload()
                    lastReleasedTimeMs.remove(role)
                }
            }
        }
    }

    suspend fun unloadAll() {
        mutex.withLock {
            for ((role, engine) in engines) {
                if (engine.isLoaded) {
                    engine.unload()
                    lastReleasedTimeMs.remove(role)
                    activeLeases.remove(role)
                }
            }
        }
    }
}
