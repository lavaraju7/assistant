package com.assistant.domain.knowledge

import kotlinx.coroutines.CancellationException
import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed interface IndexingProgress {
    data class Started(val documentId: String) : IndexingProgress
    data class Embedding(val documentId: String, val completed: Int, val total: Int) : IndexingProgress
    data class Completed(val documentId: String, val chunkCount: Int) : IndexingProgress
    data class Failed(val documentId: String, val reason: String) : IndexingProgress
}

/**
 * Resumable indexing job (ARCHITECTURE.md section 10): parse -> chunk -> embed -> index, under an
 * [ModelResidencyManager] lease so the embedding model coexists with whatever else is resident.
 * Resumable because it is driven by [documentId]: any chunk already embedded with the active
 * embedding model (found in [KnowledgeRepository]) from an earlier, interrupted run is skipped.
 */
class IndexDocumentUseCase(
    private val knowledgeRepository: KnowledgeRepository,
    private val embeddingEngine: EmbeddingEngine,
    private val modelRepository: ModelRepository,
    private val residencyManager: ModelResidencyManager? = null,
    private val chunker: DocumentChunker = DocumentChunker()
) {
    fun execute(documentId: String, parser: DocumentParser, bytes: ByteArray): Flow<IndexingProgress> = flow {
        emit(IndexingProgress.Started(documentId))
        knowledgeRepository.updateStatus(documentId, DocumentStatus.INDEXING)

        val parseResult = parser.parse(bytes)
        if (parseResult is DomainResult.Failure) {
            knowledgeRepository.updateStatus(documentId, DocumentStatus.FAILED, parseResult.message)
            emit(IndexingProgress.Failed(documentId, parseResult.message))
            return@flow
        }
        val parsedDocument = (parseResult as DomainResult.Success).data

        val allChunks = chunker.chunk(documentId, parsedDocument)
        if (allChunks.isEmpty()) {
            val reason = "No chunkable content"
            knowledgeRepository.updateStatus(documentId, DocumentStatus.FAILED, reason)
            emit(IndexingProgress.Failed(documentId, reason))
            return@flow
        }
        knowledgeRepository.saveAnalysis(
            documentId,
            parsedDocument.metadata,
            DocumentQuality.measure(bytes.size.toLong(), parsedDocument, allChunks)
        )

        val embeddingModel = modelRepository.getInstalledModelsByRole(ModelRole.EMBEDDING).firstOrNull()
        if (embeddingModel == null) {
            val reason = "No embedding model installed"
            knowledgeRepository.updateStatus(documentId, DocumentStatus.FAILED, reason)
            emit(IndexingProgress.Failed(documentId, reason))
            return@flow
        }

        val alreadyEmbeddedIndices = knowledgeRepository.getChunks(documentId)
            .filter { it.embeddingModelId == embeddingModel.id }
            .map { it.chunk.index }
            .toSet()
        val remaining = allChunks.filter { it.index !in alreadyEmbeddedIndices }

        if (remaining.isEmpty()) {
            knowledgeRepository.updateStatus(documentId, DocumentStatus.READY)
            emit(IndexingProgress.Completed(documentId, allChunks.size))
            return@flow
        }

        var completed = allChunks.size - remaining.size
        val embedBlock: suspend () -> Unit = {
            // Saved in batches: each save rebuilds the whole keyword index, so one save per
            // passage made import time grow with the square of the library (O1). Each batch is
            // still saved as it finishes, so an interrupted import resumes where it stopped.
            for (batch in remaining.chunked(SAVE_BATCH_SIZE)) {
                val vectors = embeddingEngine.embed(batch.map { it.text })
                check(vectors.size == batch.size) { "Embedding returned ${vectors.size} vectors for ${batch.size} passages" }
                knowledgeRepository.saveChunks(batch.zip(vectors) { chunk, vector -> EmbeddedChunk(chunk, vector, embeddingModel.id) })
                completed += batch.size
                emit(IndexingProgress.Embedding(documentId, completed, allChunks.size))
            }
        }

        try {
            if (residencyManager != null) {
                residencyManager.withModel(embeddingModel) { embedBlock() }
            } else {
                embedBlock()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = e.message ?: "Embedding failed"
            knowledgeRepository.updateStatus(documentId, DocumentStatus.FAILED, reason)
            emit(IndexingProgress.Failed(documentId, reason))
            return@flow
        }

        knowledgeRepository.updateStatus(documentId, DocumentStatus.READY)
        emit(IndexingProgress.Completed(documentId, allChunks.size))
    }

    companion object {
        /** Passages embedded and saved together; bounds both keyword-index rebuilds and lost work. */
        const val SAVE_BATCH_SIZE = 16
    }
}
