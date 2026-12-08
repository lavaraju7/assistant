package com.assistant.data.knowledge

import com.assistant.domain.knowledge.DocumentImporter
import com.assistant.domain.common.AppDispatchers
import android.content.Context
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.IndexDocumentUseCase
import com.assistant.domain.knowledge.IndexingProgress
import com.assistant.domain.knowledge.KnowledgeDocument
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.knowledge.MAX_DOCUMENT_BYTES
import com.assistant.data.files.SizeLimitExceededException
import com.assistant.data.files.readBounded
import com.assistant.data.files.safeFileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores a picked file in app storage, encrypted (PRAGMA_FINDINGS G5), and runs it through
 * [IndexDocumentUseCase] (F8.2, M7 Task 6).
 */
@Singleton
class ImportDocumentUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val knowledgeRepository: KnowledgeRepository,
    private val indexDocumentUseCase: IndexDocumentUseCase,
    private val parserFactory: DocumentParserFactory,
    private val documentCipher: DocumentFileCipher,
    private val dispatchers: AppDispatchers
) : DocumentImporter {
    private val documentsDir: File by lazy { File(context.filesDir, "documents").apply { mkdirs() } }

    override fun import(pickedName: String, category: String, inputStream: InputStream): Flow<IndexingProgress> = flow {
        val documentId = UUID.randomUUID().toString()
        val fileName = safeFileName(pickedName)
        val format = fileName?.let { DocumentParserFactory.formatForFileName(it) }

        if (fileName == null || format == null) {
            inputStream.close()
            emit(IndexingProgress.Failed(documentId, "Unsupported file type: $pickedName"))
            return@flow
        }

        // Read through a bounded stream: a pick over the size limit is refused without being
        // read whole, and a write failure is a Failed step, not an escaped exception (F10).
        // Only ciphertext reaches the disk (G5).
        val destFile = File(documentsDir, "$documentId-$fileName")
        val bytes = try {
            withContext(dispatchers.io) {
                val plaintext = inputStream.use { readBounded(it, MAX_DOCUMENT_BYTES) }
                documentCipher.write(plaintext, destFile)
                plaintext
            }
        } catch (e: CancellationException) {
            destFile.delete()
            throw e
        } catch (e: SizeLimitExceededException) {
            emit(IndexingProgress.Failed(documentId, "File is larger than the ${MAX_DOCUMENT_BYTES / (1024 * 1024)} MB limit"))
            return@flow
        } catch (e: Exception) {
            destFile.delete()
            emit(IndexingProgress.Failed(documentId, e.message ?: "Failed to read file"))
            return@flow
        }

        knowledgeRepository.saveDocument(
            KnowledgeDocument(
                id = documentId,
                title = fileName,
                category = category,
                format = format,
                path = destFile.absolutePath,
                status = DocumentStatus.PENDING,
                createdAtMs = System.currentTimeMillis()
            )
        )

        indexDocumentUseCase.execute(documentId, parserFactory.forFormat(format), bytes).collect { emit(it) }
    }

    /** Re-reads the stored file and re-runs the full pipeline, replacing any existing chunks. */
    override fun reindex(documentId: String): Flow<IndexingProgress> = flow {
        val document = knowledgeRepository.getDocument(documentId)
        if (document == null) {
            emit(IndexingProgress.Failed(documentId, "Document not found"))
            return@flow
        }

        val file = File(document.path)
        if (!file.exists()) {
            emit(IndexingProgress.Failed(documentId, "Source file is missing"))
            return@flow
        }

        val bytes = try {
            withContext(dispatchers.io) {
                documentCipher.read(file).also { documentCipher.encryptInPlace(file) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(IndexingProgress.Failed(documentId, "Source file could not be read"))
            return@flow
        }
        knowledgeRepository.clearChunks(documentId)
        indexDocumentUseCase.execute(documentId, parserFactory.forFormat(document.format), bytes).collect { emit(it) }
    }

    /**
     * Encrypts documents imported before G5, which were stored as plaintext. Safe to run on every
     * start: encrypted files are skipped. Returns how many files were converted.
     */
    suspend fun encryptLegacyDocuments(): Int = withContext(dispatchers.io) {
        documentsDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .count { file ->
                try {
                    documentCipher.encryptInPlace(file)
                } catch (e: Exception) {
                    false // left as it is; retried next start
                }
            }
    }
}
