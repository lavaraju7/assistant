package com.assistant.data.knowledge

import com.assistant.data.db.dao.ChunkDao
import com.assistant.data.db.dao.DocumentDao
import com.assistant.data.db.entity.ChunkEntity
import com.assistant.data.db.entity.DocumentEntity
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.EmbeddedChunk
import com.assistant.domain.knowledge.KnowledgeDocument
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.knowledge.RetrievalCandidate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KnowledgeRepositoryImpl @Inject constructor(
    private val documentDao: DocumentDao,
    private val chunkDao: ChunkDao
) : KnowledgeRepository {

    override fun observeDocuments(): Flow<List<KnowledgeDocument>> =
        documentDao.observeAllDocuments().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getDocument(id: String): KnowledgeDocument? = documentDao.getDocument(id)?.toDomain()

    override suspend fun saveDocument(document: KnowledgeDocument) {
        documentDao.insertDocument(document.toEntity())
    }

    override suspend fun updateStatus(id: String, status: DocumentStatus, failureReason: String?) {
        documentDao.updateStatus(id, status.name, failureReason)
    }

    override suspend fun getChunks(documentId: String): List<EmbeddedChunk> =
        chunkDao.getChunksForDocument(documentId).map { it.toDomain() }

    override suspend fun getRetrievalCandidates(): List<RetrievalCandidate> =
        chunkDao.getChunksWithDocument().map {
            RetrievalCandidate(
                embedded = it.chunk.toDomain(),
                documentTitle = it.documentTitle,
                documentStatus = DocumentStatus.valueOf(it.documentStatus)
            )
        }

    override suspend fun getChunkEmbeddingModelIds(): Map<String, Set<String>> =
        chunkDao.getDocumentEmbeddingModels()
            .groupBy({ it.documentId }, { it.embeddingModelId })
            .mapValues { (_, ids) -> ids.toSet() }

    override suspend fun saveChunks(chunks: List<EmbeddedChunk>) {
        if (chunks.isEmpty()) return
        chunkDao.insertChunksAndRebuildFts(chunks.map { it.toEntity() })
    }

    override suspend fun clearChunks(documentId: String) {
        chunkDao.deleteChunksForDocumentAndRebuildFts(documentId)
    }

    override suspend fun deleteDocument(id: String) {
        val document = documentDao.getDocument(id)
        chunkDao.deleteChunksForDocumentAndRebuildFts(id)
        documentDao.deleteDocument(id)
        document?.path?.let { java.io.File(it).delete() }
    }
}

private fun DocumentEntity.toDomain() = KnowledgeDocument(
    id = id,
    title = title,
    category = category,
    format = DocumentFormat.valueOf(format),
    path = path,
    status = DocumentStatus.valueOf(status),
    failureReason = failureReason,
    createdAtMs = createdAt
)

private fun KnowledgeDocument.toEntity() = DocumentEntity(
    id = id,
    title = title,
    category = category,
    format = format.name,
    path = path,
    status = status.name,
    failureReason = failureReason,
    createdAt = createdAtMs
)

private fun ChunkEntity.toDomain() = EmbeddedChunk(
    chunk = DocumentChunk(
        documentId = documentId,
        index = chunkIndex,
        sectionTitle = sectionTitle,
        page = page,
        text = text
    ),
    embedding = EmbeddingCodec.decode(embedding),
    embeddingModelId = embeddingModelId
)

private fun EmbeddedChunk.toEntity() = ChunkEntity(
    documentId = chunk.documentId,
    chunkIndex = chunk.index,
    sectionTitle = chunk.sectionTitle,
    page = chunk.page,
    text = chunk.text,
    embedding = EmbeddingCodec.encode(embedding),
    embeddingModelId = embeddingModelId
)
