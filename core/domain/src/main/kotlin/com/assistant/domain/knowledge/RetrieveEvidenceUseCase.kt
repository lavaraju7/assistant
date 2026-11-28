package com.assistant.domain.knowledge

import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.prompt.EvidenceChunk
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.retrieval.HybridRetrieval
import com.assistant.domain.retrieval.KeywordSearch

data class RetrievedEvidence(
    val evidenceChunks: List<EvidenceChunk>,
    val chunksBySourceIndex: Map<Int, DocumentChunk>
)

/**
 * Embeds the query, runs [HybridRetrieval] over every indexed chunk, and numbers the results as
 * `[S1]`-style [EvidenceChunk]s for [com.assistant.domain.prompt.PromptBuilder] (ARCHITECTURE.md
 * sections 5, 6, 10). Additive by design (P1): when nothing clears the similarity threshold this
 * returns no evidence and the caller's prompt simply omits `<retrieved_evidence>`.
 */
class RetrieveEvidenceUseCase(
    private val knowledgeRepository: KnowledgeRepository,
    private val embeddingEngine: EmbeddingEngine,
    private val modelRepository: ModelRepository,
    keywordSearch: KeywordSearch = KeywordSearch { _, _ -> emptyList() },
    private val residencyManager: ModelResidencyManager? = null,
    similarityThreshold: Float = 0.60f
) {
    private val hybridRetrieval = HybridRetrieval(keywordSearch = keywordSearch, similarityThreshold = similarityThreshold)

    suspend fun execute(query: String, limit: Int = 3): RetrievedEvidence {
        val embeddingModel = modelRepository.getInstalledModelsByRole(ModelRole.EMBEDDING).firstOrNull()
            ?: return RetrievedEvidence(emptyList(), emptyMap())

        val allChunks = knowledgeRepository.getAllChunks()
        if (allChunks.isEmpty()) return RetrievedEvidence(emptyList(), emptyMap())

        val embedBlock: suspend () -> FloatArray = { embeddingEngine.embed(listOf(query)).first() }
        val queryEmbedding = if (residencyManager != null) {
            residencyManager.withModel(embeddingModel) { embedBlock() }
        } else {
            embedBlock()
        }

        val candidates = allChunks.map { it.chunk to it.embedding }
        val ranked = hybridRetrieval.retrieve(query, queryEmbedding, candidates, limit)

        val chunksBySourceIndex = mutableMapOf<Int, DocumentChunk>()
        val evidenceChunks = ranked.mapIndexed { index, chunk ->
            val sourceIndex = index + 1
            chunksBySourceIndex[sourceIndex] = chunk
            EvidenceChunk(sourceIndex = sourceIndex, title = chunk.sectionTitle ?: "Document ${chunk.documentId}", text = chunk.text)
        }

        return RetrievedEvidence(evidenceChunks, chunksBySourceIndex)
    }
}
