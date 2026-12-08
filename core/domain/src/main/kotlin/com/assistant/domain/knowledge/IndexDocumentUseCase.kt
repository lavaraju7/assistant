package com.assistant.domain.knowledge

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
            for (chunk in remaining) {
                val vector = embeddingEngine.embed(listOf(chunk.text)).first()
                knowledgeRepository.saveChunks(listOf(EmbeddedChunk(chunk, vector, embeddingModel.id)))
                completed++
                emit(IndexingProgress.Embedding(documentId, completed, allChunks.size))
            }
        }

        try {
            if (residencyManager != null) {
                residencyManager.withModel(embeddingModel) { embedBlock() }
            } else {
                embedBlock()
            }
        } catch (e: Exception) {
            val reason = e.message ?: "Embedding failed"
            knowledgeRepository.updateStatus(documentId, DocumentStatus.FAILED, reason)
            emit(IndexingProgress.Failed(documentId, reason))
            return@flow
        }

        knowledgeRepository.updateStatus(documentId, DocumentStatus.READY)
        emit(IndexingProgress.Completed(documentId, allChunks.size))
    }
}
