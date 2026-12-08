package com.assistant.data.evaluation

import kotlinx.coroutines.CancellationException
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.PackValidationResult
import com.assistant.domain.evaluation.PackValidator
import com.assistant.domain.evaluation.PackVersion
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class CoachingPackRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context?,
    private val dataStore: DataStore<Preferences>,
    @Named("packsDir") private val packsDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : CoachingPackRepository {

    private object PreferencesKeys {
        val ACTIVE_PACK_ID = stringPreferencesKey("active_coaching_pack_id")
        val ACTIVE_PACK_VERSION = stringPreferencesKey("active_coaching_pack_version")
    }

    private val mutex = Mutex()
    private val installedPacksState = MutableStateFlow<List<CoachingPack>>(emptyList())
    @Volatile
    private var isInitialized = false

    private val defaultActivePackId = "pack-communication-mastery"
    private val defaultActivePackVersion = "1.0.0"

    /**
     * Packs are read on first use, on [ioDispatcher] under the lock, not in a constructor that
     * may run on the main thread (PRAGMA_FINDINGS F22).
     */
    private suspend fun ensureInitialized() {
        if (isInitialized) return
        withContext(ioDispatcher) {
            mutex.withLock {
                if (!isInitialized) {
                    refreshInstalledPacksLocked()
                    isInitialized = true
                }
            }
        }
    }

    /** Re-reads the packs folder, for example after "delete everything" removed it (F22). */
    override suspend fun reload() {
        withContext(ioDispatcher) {
            mutex.withLock {
                refreshInstalledPacksLocked()
                isInitialized = true
            }
        }
    }

    private fun refreshInstalledPacksLocked() {
        if (!packsDir.exists()) {
            packsDir.mkdirs()
        }

        val packsMap = mutableMapOf<Pair<String, String>, CoachingPack>()

        // 1. Built-in packs from assets or domain fallback
        val builtIns = loadBuiltInPacks()
        builtIns.forEach { pack ->
            packsMap[Pair(pack.id, pack.version)] = pack
        }

        // 2. Custom/Imported packs from disk
        val files = packsDir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) } ?: emptyArray()
        for (file in files) {
            try {
                val json = file.readText()
                val result = PackValidator.parseAndValidate(json)
                if (result is PackValidationResult.Valid) {
                    packsMap[Pair(result.pack.id, result.pack.version)] = result.pack
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Skip invalid or corrupt file on disk
            }
        }

        installedPacksState.value = packsMap.values.toList().sortedBy { it.name }
    }

    private fun loadBuiltInPacks(): List<CoachingPack> {
        val loaded = mutableListOf<CoachingPack>()
        val assetPacks = listOf(
            "communication_mastery.json",
            "storytelling.json",
            "technical_interview.json",
            "system_design_interview.json",
            "senior_engineer_interview.json",
            "leadership_communication.json"
        )

        val assets = context?.assets
        if (assets != null) {
            for (fileName in assetPacks) {
                try {
                    val json = assets.open("packs/$fileName").bufferedReader().use { it.readText() }
                    val result = PackValidator.parseAndValidate(json)
                    if (result is PackValidationResult.Valid) {
                        loaded.add(result.pack)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // If asset loading fails, fall back to domain constants
                }
            }
        }

        return if (loaded.isNotEmpty()) loaded else BuiltInPacks.ALL_BUILT_IN_PACKS
    }

    override fun getInstalledPacks(): Flow<List<CoachingPack>> = flow {
        ensureInitialized()
        emitAll(installedPacksState)
    }

    override suspend fun getPack(id: String, version: String?): CoachingPack? = withContext(ioDispatcher) {
        ensureInitialized()
        val all = installedPacksState.value.filter { it.id == id }
        if (all.isEmpty()) return@withContext null

        if (version != null) {
            all.firstOrNull { it.version == version }
        } else {
            // Latest by semantic version, not text order (F21)
            all.maxWithOrNull(compareBy(PackVersion) { it.version })
        }
    }

    override fun getActivePack(): Flow<CoachingPack?> {
        val activePointerFlow = dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs ->
                val id = prefs[PreferencesKeys.ACTIVE_PACK_ID] ?: defaultActivePackId
                val ver = prefs[PreferencesKeys.ACTIVE_PACK_VERSION] ?: defaultActivePackVersion
                Pair(id, ver)
            }

        return combine(activePointerFlow, getInstalledPacks()) { pointer, packs ->
            val match = packs.firstOrNull { it.id == pointer.first && it.version == pointer.second }
                ?: packs.firstOrNull { it.id == defaultActivePackId }
                ?: packs.firstOrNull()
            match
        }
    }

    override suspend fun setActivePack(id: String, version: String): DomainResult<Unit> = withContext(ioDispatcher) {
        ensureInitialized()
        val exists = installedPacksState.value.any { it.id == id && it.version == version }
        if (!exists) {
            return@withContext DomainResult.Failure("Coaching pack '$id' (version $version) is not installed")
        }

        try {
            dataStore.edit { prefs ->
                prefs[PreferencesKeys.ACTIVE_PACK_ID] = id
                prefs[PreferencesKeys.ACTIVE_PACK_VERSION] = version
            }
            DomainResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure("Failed to update active pack: ${e.message}", e)
        }
    }

    override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> = withContext(ioDispatcher) {
        val validationResult = PackValidator.parseAndValidate(jsonContent)
        if (validationResult is PackValidationResult.Invalid) {
            val errorDetails = validationResult.errors.joinToString("; ") { "${it.field}: ${it.message}" }
            return@withContext DomainResult.Failure("Pack validation failed: $errorDetails")
        }

        val pack = (validationResult as PackValidationResult.Valid).pack
        // An import must not silently replace a built-in pack of the same id and version (F22).
        if (BuiltInPacks.ALL_BUILT_IN_PACKS.any { it.id == pack.id && it.version == pack.version }) {
            return@withContext DomainResult.Failure(
                "Pack '${pack.id}' version ${pack.version} is built in. Give the imported pack a new id or version."
            )
        }
        ensureInitialized()

        mutex.withLock {
            try {
                if (!packsDir.exists()) {
                    packsDir.mkdirs()
                }
                val targetFile = File(packsDir, "${pack.id}_${pack.version}.json")
                targetFile.writeText(jsonContent)
                refreshInstalledPacksLocked()
                DomainResult.Success(pack)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DomainResult.Failure("Failed to persist coaching pack to disk: ${e.message}", e)
            }
        }
    }

    override suspend fun deletePack(id: String, version: String): DomainResult<Unit> = withContext(ioDispatcher) {
        ensureInitialized()

        val isBuiltIn = BuiltInPacks.ALL_BUILT_IN_PACKS.any { it.id == id }
        if (isBuiltIn) {
            return@withContext DomainResult.Failure("Built-in packs cannot be deleted")
        }

        mutex.withLock {
            try {
                val targetFile = File(packsDir, "${id}_${version}.json")
                if (targetFile.exists()) {
                    targetFile.delete()
                }

                // If active pack was deleted, reset pointer to default
                val currentActiveId = dataStore.data.map { it[PreferencesKeys.ACTIVE_PACK_ID] }.first()
                val currentActiveVer = dataStore.data.map { it[PreferencesKeys.ACTIVE_PACK_VERSION] }.first()
                if (currentActiveId == id && currentActiveVer == version) {
                    dataStore.edit { prefs ->
                        prefs[PreferencesKeys.ACTIVE_PACK_ID] = defaultActivePackId
                        prefs[PreferencesKeys.ACTIVE_PACK_VERSION] = defaultActivePackVersion
                    }
                }

                refreshInstalledPacksLocked()
                DomainResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DomainResult.Failure("Failed to delete coaching pack: ${e.message}", e)
            }
        }
    }
}
