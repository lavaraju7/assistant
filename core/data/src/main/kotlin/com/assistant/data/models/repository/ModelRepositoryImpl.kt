package com.assistant.data.models.repository

import android.content.Context
import android.os.StatFs
import com.assistant.data.db.dao.InstalledModelDao
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.files.safeFileName
import com.assistant.data.models.catalog.ModelCatalogDataSource
import com.assistant.data.models.catalog.ModelCatalogSource
import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.ChatRole
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import com.assistant.domain.residency.ModelResidencyManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
class ModelRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDataSource: ModelCatalogSource,
    private val installedModelDao: InstalledModelDao,
    private val llmEngine: LlmEngine,
    // A Provider breaks the cycle ModelResidencyManager -> ModelResolver -> ModelRepository.
    private val residencyManager: Provider<ModelResidencyManager>
) : ModelRepository {

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    override fun getInstalledModels(): Flow<List<InstalledModel>> =
        installedModelDao.getAllModelsFlow().map { list -> list.map { it.toDomain() } }

    override suspend fun getInstalledModel(id: String): InstalledModel? =
        installedModelDao.getModel(id)?.toDomain()

    override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> =
        installedModelDao.getModelsByRole(role.name).map { it.toDomain() }

    override fun getCatalog(): Flow<List<CatalogModel>> = flow {
        emit(catalogDataSource.loadCatalog())
    }

    override suspend fun deleteModel(id: String): DomainResult<Unit> = withContext(Dispatchers.IO) {
        val model = installedModelDao.getModel(id)
        if (model != null) {
            val file = File(model.path)
            if (file.exists()) {
                // Multi-file models are installed as a folder.
                file.deleteRecursively()
            }
            installedModelDao.deleteModel(id)
        }
        DomainResult.Success(Unit)
    }

    override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = withContext(Dispatchers.IO) {
        if (model.role == ModelRole.CHAT || model.role == ModelRole.CHAT_FALLBACK) {
            // Through the residency manager, so a smoke test never unloads a model another
            // caller is using: it waits for that lease to end (PRAGMA_FINDINGS F3).
            try {
                residencyManager.get().withModel(model) {
                    val request = GenerationRequest(
                        messages = listOf(ChatMessage(ChatRole.USER, "Hello")),
                        maxTokens = 8
                    )
                    var tokensGenerated = 0
                    llmEngine.generate(request).collect {
                        tokensGenerated++
                    }
                    if (tokensGenerated > 0) {
                        DomainResult.Success(Unit)
                    } else {
                        DomainResult.Failure("Smoke test failed: 0 tokens generated")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DomainResult.Failure("Smoke test error: ${e.message}")
            }
        } else {
            val file = File(model.path)
            val present = if (file.isDirectory) {
                file.listFiles()?.let { files -> files.isNotEmpty() && files.all { it.length() > 0 } } == true
            } else {
                file.isFile && file.length() > 0
            }
            if (present) {
                DomainResult.Success(Unit)
            } else {
                DomainResult.Failure("Model file missing or empty: ${model.path}")
            }
        }
    }

    override suspend fun importModel(
        fileName: String,
        inputStream: InputStream,
        expectedSha256: String?,
        onProgress: (bytesCopied: Long) -> Unit
    ): DomainResult<InstalledModel> = withContext(Dispatchers.IO) {
        // Only the last path segment is used, so a picked name cannot write outside models/ (F9).
        val fileName = safeFileName(fileName)
            ?: return@withContext DomainResult.Failure("Import failed: the file has no usable name")
        val importedId = fileName.removeSuffix(".gguf").removeSuffix(".litertlm")
        // An import must never overwrite a verified catalog model's row (F9).
        if (catalogDataSource.loadCatalog().any { it.id == importedId }) {
            return@withContext DomainResult.Failure(
                "Import failed: \"$importedId\" is the name of a catalog model. Rename the file and try again."
            )
        }
        val tempFile = File(modelsDir, "${fileName}.tmp")
        if (tempFile.exists()) tempFile.delete()

        val digest = MessageDigest.getInstance("SHA-256")
        try {
            var bytesCopied = 0L
            FileOutputStream(tempFile).use { fos ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                while (inputStream.read(buffer).also { read = it } != -1) {
                    fos.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    bytesCopied += read
                    onProgress(bytesCopied)
                }
                fos.flush()
            }

            val calculatedSha = digest.digest().joinToString("") { "%02x".format(it) }

            if (expectedSha256 != null && !calculatedSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                tempFile.delete()
                return@withContext DomainResult.Failure("SHA-256 checksum mismatch on import")
            }

            val runtime = when {
                fileName.endsWith(".litertlm", ignoreCase = true) -> "litertlm"
                else -> "llama.cpp"
            }

            if (runtime == "llama.cpp") {
                if (tempFile.length() < 4) {
                    tempFile.delete()
                    return@withContext DomainResult.Failure("Corrupt or non-model file: file too small or invalid format")
                }
                val magic = ByteArray(4)
                FileInputStream(tempFile).use { it.read(magic) }
                val magicStr = String(magic, Charsets.US_ASCII)
                if (magicStr != "GGUF") {
                    tempFile.delete()
                    return@withContext DomainResult.Failure("Corrupt or non-model file: header does not match GGUF format (found: '$magicStr')")
                }
            } else {
                // .litertlm is Google's own bundle container; no public magic-byte check to
                // validate against, so just reject anything implausibly small.
                if (tempFile.length() < 1024) {
                    tempFile.delete()
                    return@withContext DomainResult.Failure("Corrupt or non-model file: file too small or invalid format")
                }
            }

            val destinationFile = File(modelsDir, fileName)
            if (destinationFile.exists()) destinationFile.delete()

            if (!tempFile.renameTo(destinationFile)) {
                tempFile.copyTo(destinationFile, overwrite = true)
                tempFile.delete()
            }

            val candidate = InstalledModel(
                id = importedId,
                role = ModelRole.CHAT,
                runtime = runtime,
                displayName = importedId,
                fileName = fileName,
                path = destinationFile.absolutePath,
                sizeBytes = destinationFile.length(),
                sha256 = calculatedSha,
                status = ModelStatus.INSTALLED,
                license = "User Imported",
                downloadUrl = null
            )

            val smokeResult = smokeTestModel(candidate)
            if (smokeResult is DomainResult.Failure) {
                destinationFile.delete()
                return@withContext DomainResult.Failure("Smoke test failed: ${smokeResult.message}")
            }

            installedModelDao.upsertModel(InstalledModelEntity.fromDomain(candidate))
            DomainResult.Success(candidate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            DomainResult.Failure("Import failed: ${e.message}")
        }
    }

    override suspend fun registerDownloadedModel(
        catalogModel: CatalogModel,
        downloadedFile: File
    ): DomainResult<InstalledModel> = withContext(Dispatchers.IO) {
        if (!downloadedFile.exists()) {
            return@withContext DomainResult.Failure("Downloaded file not found at ${downloadedFile.absolutePath}")
        }
        if (!sha256Of(downloadedFile).equals(catalogModel.sha256.trim(), ignoreCase = true)) {
            downloadedFile.delete()
            return@withContext DomainResult.Failure("SHA-256 checksum mismatch for ${catalogModel.displayName}")
        }

        val destFile = File(modelsDir, catalogModel.fileName)
        moveInto(downloadedFile, destFile)
        recordAndSmokeTest(catalogModel, destFile, destFile.length())
    }

    override suspend fun registerDownloadedFiles(
        catalogModel: CatalogModel,
        downloadedFiles: List<File>
    ): DomainResult<InstalledModel> = withContext(Dispatchers.IO) {
        if (!catalogModel.isMultiFile) {
            return@withContext registerDownloadedModel(catalogModel, downloadedFiles.single())
        }
        if (catalogModel.archive != null) {
            return@withContext registerArchiveModel(catalogModel, downloadedFiles)
        }
        val specs = catalogModel.downloadFiles
        if (downloadedFiles.size != specs.size || downloadedFiles.any { !it.isFile }) {
            downloadedFiles.forEach { it.delete() }
            return@withContext DomainResult.Failure("Some files of ${catalogModel.displayName} are missing")
        }
        // Verify every file before moving any, so a bad download never leaves a partial folder.
        specs.zip(downloadedFiles).firstOrNull { (spec, file) ->
            !sha256Of(file).equals(spec.sha256.trim(), ignoreCase = true)
        }?.let { (spec, _) ->
            downloadedFiles.forEach { it.delete() }
            return@withContext DomainResult.Failure("SHA-256 checksum mismatch for ${spec.fileName}")
        }

        val folder = File(modelsDir, catalogModel.fileName)
        val recoveringInPlace = downloadedFiles.all { it.parentFile?.canonicalPath == folder.canonicalPath }
        if (!recoveringInPlace) {
            if (folder.exists()) folder.deleteRecursively()
            folder.mkdirs()
        }
        specs.zip(downloadedFiles).forEach { (spec, file) -> moveInto(file, File(folder, spec.fileName)) }
        recordAndSmokeTest(catalogModel, folder, specs.sumOf { File(folder, it.fileName).length() })
    }

    /**
     * Installs a model published as an archive (decision 48): checks the archive's SHA-256,
     * extracts only the listed files into a staging folder, checks each, then swaps the folder
     * into place. Recovering an already-extracted folder only re-checks its files.
     */
    private suspend fun registerArchiveModel(
        catalogModel: CatalogModel,
        downloadedFiles: List<File>
    ): DomainResult<InstalledModel> {
        val archive = catalogModel.archive ?: return DomainResult.Failure("No archive for ${catalogModel.displayName}")
        val folder = File(modelsDir, catalogModel.fileName)

        val recoveringInPlace = downloadedFiles.size == catalogModel.files.size &&
            downloadedFiles.all { it.parentFile?.canonicalPath == folder.canonicalPath }
        if (recoveringInPlace) {
            catalogModel.files.firstOrNull { spec ->
                val f = File(folder, spec.fileName)
                !f.isFile || !sha256Of(f).equals(spec.sha256.trim(), ignoreCase = true)
            }?.let { spec ->
                folder.deleteRecursively()
                return DomainResult.Failure("SHA-256 checksum mismatch for ${spec.fileName}")
            }
            return recordAndSmokeTest(catalogModel, folder, catalogModel.files.sumOf { File(folder, it.fileName).length() })
        }

        val archiveFile = downloadedFiles.singleOrNull()?.takeIf { it.isFile }
            ?: return DomainResult.Failure("The download of ${catalogModel.displayName} is missing")
        if (!sha256Of(archiveFile).equals(archive.sha256.trim(), ignoreCase = true)) {
            archiveFile.delete()
            return DomainResult.Failure("SHA-256 checksum mismatch for ${archive.fileName}")
        }

        val staging = File(modelsDir, "${catalogModel.fileName}.extracting")
        val extracted = com.assistant.data.models.install.ArchiveExtractor.extractTarBz2(archiveFile, staging, catalogModel.files)
        archiveFile.delete()
        if (extracted is com.assistant.data.models.install.ArchiveExtractor.Result.Failure) {
            return DomainResult.Failure(extracted.message)
        }
        if (folder.exists()) folder.deleteRecursively()
        if (!staging.renameTo(folder)) {
            staging.copyRecursively(folder, overwrite = true)
            staging.deleteRecursively()
        }
        return recordAndSmokeTest(catalogModel, folder, catalogModel.files.sumOf { File(folder, it.fileName).length() })
    }

    override suspend fun findUnregisteredModelFile(catalogModel: CatalogModel): File? = withContext(Dispatchers.IO) {
        if (installedModelDao.getModel(catalogModel.id) != null) return@withContext null
        val target = File(modelsDir, catalogModel.fileName)
        if (catalogModel.isMultiFile) {
            target.takeIf { folder ->
                // The installed files: for an archive model these are what was extracted, not the archive.
                folder.isDirectory && catalogModel.files.all { File(folder, it.fileName).let { f -> f.isFile && f.length() > 0 } }
            }
        } else {
            target.takeIf { it.isFile && it.length() > 0 }
        }
    }

    /** Moves [source] to [dest]; recovering a file that is already in place must not delete it. */
    private fun moveInto(source: File, dest: File) {
        if (source.canonicalPath == dest.canonicalPath) return
        if (dest.exists()) dest.delete()
        if (!source.renameTo(dest)) {
            source.copyTo(dest, overwrite = true)
            source.delete()
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            var read: Int
            while (fis.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun recordAndSmokeTest(
        catalogModel: CatalogModel,
        installedAt: File,
        sizeBytes: Long
    ): DomainResult<InstalledModel> {
        val candidate = InstalledModel(
            id = catalogModel.id,
            role = catalogModel.role,
            runtime = catalogModel.runtime,
            displayName = catalogModel.displayName,
            fileName = catalogModel.fileName,
            path = installedAt.absolutePath,
            sizeBytes = sizeBytes,
            sha256 = catalogModel.sha256,
            status = ModelStatus.INSTALLED,
            license = catalogModel.license,
            downloadUrl = catalogModel.downloadFiles.firstOrNull()?.downloadUrl
        )

        // Record the file before the smoke test: loading a multi-GB model can get the process
        // killed, and a file with no row would be invisible yet still occupy storage. Until the
        // smoke test passes, the model is not usable, so it is recorded as INCOMPATIBLE.
        val incompatible = candidate.copy(status = ModelStatus.INCOMPATIBLE)
        installedModelDao.upsertModel(InstalledModelEntity.fromDomain(incompatible))

        val smokeResult = try {
            smokeTestModel(candidate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure(e.message ?: e.javaClass.simpleName)
        }
        if (smokeResult is DomainResult.Failure) {
            return DomainResult.Failure("Model failed smoke test: ${smokeResult.message}")
        }

        installedModelDao.upsertModel(InstalledModelEntity.fromDomain(candidate))
        return DomainResult.Success(candidate)
    }

    override suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val statFs = StatFs(context.filesDir.absolutePath)
        val freeBytes = statFs.availableBytes
        val totalBytes = statFs.totalBytes
        val modelsUsedBytes = modelsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        StorageStats(
            freeBytes = freeBytes,
            totalBytes = totalBytes,
            modelsUsedBytes = modelsUsedBytes
        )
    }
}
