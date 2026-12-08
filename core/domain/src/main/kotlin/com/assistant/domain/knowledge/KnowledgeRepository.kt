package com.assistant.domain.knowledge

import kotlinx.coroutines.flow.Flow

enum class DocumentStatus { PENDING, INDEXING, READY, FAILED }

data class KnowledgeDocument(
    val id: String,
    val title: String,
    val category: String,
    val format: DocumentFormat,
    val path: String,
    val status: DocumentStatus,
    val failureReason: String? = null,
    val createdAtMs: Long,
    val metadata: DocumentMetadata? = null,
    val quality: DocumentQuality? = null
)

data class EmbeddedChunk(
    val chunk: DocumentChunk,
    val embedding: FloatArray,
    val embeddingModelId: String
)

/** Port for the knowledge library (F8, ARCHITECTURE.md section 10); implemented in :core:data over Room. */
interface KnowledgeRepository {
    fun observeDocuments(): Flow<List<KnowledgeDocument>>
    suspend fun getDocument(id: String): KnowledgeDocument?
    suspend fun saveDocument(document: KnowledgeDocument)
    suspend fun updateStatus(id: String, status: DocumentStatus, failureReason: String? = null)
    /** Stores what the indexing job read and measured (P2.6 Task 3); replaces earlier values. */
    suspend fun saveAnalysis(id: String, metadata: DocumentMetadata, quality: DocumentQuality)
    suspend fun getChunks(documentId: String): List<EmbeddedChunk>
    /**
     * Every stored chunk with its document's title and status, for the brute-force cosine scan
     * (ARCHITECTURE.md section 10). Not filtered: [RetrievalEligibility] decides what is used (KI4).
     */
    suspend fun getRetrievalCandidates(): List<RetrievalCandidate>
    /** Distinct embedding model ids of each document's chunks, keyed by document id (KI4). */
    suspend fun getChunkEmbeddingModelIds(): Map<String, Set<String>>
    suspend fun saveChunks(chunks: List<EmbeddedChunk>)
    /** Removes a document's chunks without deleting the document row, for a clean re-index. */
    suspend fun clearChunks(documentId: String)
    suspend fun deleteDocument(id: String)
}
