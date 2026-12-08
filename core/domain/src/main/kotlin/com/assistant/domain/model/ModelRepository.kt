package com.assistant.domain.model

import com.assistant.domain.common.DomainResult
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.io.InputStream

/** One file a catalog model is made of, with its own address and checksum. */
data class CatalogFile(
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long
)

/**
 * A compressed archive a model is published as (P2.2 Task 3, decision 48). Only `tar.bz2` is
 * supported. The model's [CatalogModel.files] then list what must come out of it.
 */
data class CatalogArchive(
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long
)

/**
 * A downloadable model. Most are one file, described by [fileName], [downloadUrl] and
 * [sha256]. A model made of several files (e.g. a Whisper encoder, decoder and token list)
 * lists them in [files]; it is installed as a folder named [fileName], [sizeBytes] is the
 * total, and the top-level [sha256]/[downloadUrl] are unused. A model published only as an
 * [archive] downloads that one file; its [files] are the files extracted from it (their
 * `downloadUrl` is empty), each checked against its own SHA-256 before install.
 */
data class CatalogModel(
    val id: String,
    val role: ModelRole,
    val runtime: String,
    val displayName: String,
    val license: String,
    val licenseUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val downloadUrl: String? = null,
    val minRamMb: Int = 4000,
    val recommendedContext: Int = 4096,
    val capabilities: Map<String, Boolean> = emptyMap(),
    val files: List<CatalogFile> = emptyList(),
    val archive: CatalogArchive? = null
) {
    /** Installed as a folder of [files] (downloaded one by one, or extracted from [archive]). */
    val isMultiFile: Boolean get() = files.isNotEmpty()

    /** The files to download, in order. Empty when the model has no download address. */
    val downloadFiles: List<CatalogFile>
        get() = archive?.let { listOf(CatalogFile(it.fileName, it.downloadUrl, it.sha256, it.sizeBytes)) }
            ?: files.ifEmpty {
            downloadUrl?.takeIf { it.isNotBlank() }
                ?.let { listOf(CatalogFile(fileName, it, sha256, sizeBytes)) }
                ?: emptyList()
        }
}

data class StorageStats(
    val freeBytes: Long,
    val totalBytes: Long,
    val modelsUsedBytes: Long
)

interface ModelRepository {
    fun getInstalledModels(): Flow<List<InstalledModel>>
    suspend fun getInstalledModel(id: String): InstalledModel?
    suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel>
    fun getCatalog(): Flow<List<CatalogModel>>
    suspend fun deleteModel(id: String): DomainResult<Unit>
    suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit>
    suspend fun importModel(
        fileName: String,
        inputStream: InputStream,
        expectedSha256: String? = null,
        onProgress: (bytesCopied: Long) -> Unit = {}
    ): DomainResult<InstalledModel>
    suspend fun registerDownloadedModel(
        catalogModel: CatalogModel,
        downloadedFile: File
    ): DomainResult<InstalledModel>
    /**
     * A catalog model's file that sits in the models directory with no record, e.g. because
     * the app was closed while the download was being verified. For a multi-file model this is
     * its folder, returned only when every file is present. Null when there is none.
     */
    suspend fun findUnregisteredModelFile(catalogModel: CatalogModel): File? = null

    /**
     * Installs a downloaded model from its files, one per entry of
     * [CatalogModel.downloadFiles] and in the same order. Single-file models go through
     * [registerDownloadedModel].
     */
    suspend fun registerDownloadedFiles(
        catalogModel: CatalogModel,
        downloadedFiles: List<File>
    ): DomainResult<InstalledModel> =
        if (!catalogModel.isMultiFile && downloadedFiles.size == 1) {
            registerDownloadedModel(catalogModel, downloadedFiles.single())
        } else {
            DomainResult.Failure("Multi-file models are not supported by this repository")
        }
    suspend fun getStorageStats(): StorageStats
}
