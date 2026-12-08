package com.assistant.domain.evaluation

import com.assistant.domain.common.DomainResult
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for managing installed and active coaching packs (F9, ARCHITECTURE.md section 12).
 *
 * Rules:
 * - Every installed version is kept (rollback is a single pointer change).
 * - Only packs passing [PackValidator] can be installed.
 * - Zero network access (packs ship bundled in assets or imported locally).
 */
interface CoachingPackRepository {
    /**
     * Observes all installed coaching packs and their versions.
     */
    fun getInstalledPacks(): Flow<List<CoachingPack>>

    /** Re-reads installed packs from storage, for example after personal data was deleted. */
    suspend fun reload() {}

    /**
     * Retrieves a specific pack by id and optional version (defaults to latest installed version if omitted).
     */
    suspend fun getPack(id: String, version: String? = null): CoachingPack?

    /**
     * Observes the currently active coaching pack.
     */
    fun getActivePack(): Flow<CoachingPack?>

    /**
     * Sets the active coaching pack pointer.
     */
    suspend fun setActivePack(id: String, version: String): DomainResult<Unit>

    /**
     * Validates and installs a coaching pack from raw JSON content.
     */
    suspend fun installPack(jsonContent: String): DomainResult<CoachingPack>

    /**
     * Deletes a specific version of an installed pack. Built-in packs cannot be deleted.
     */
    suspend fun deletePack(id: String, version: String): DomainResult<Unit>
}
