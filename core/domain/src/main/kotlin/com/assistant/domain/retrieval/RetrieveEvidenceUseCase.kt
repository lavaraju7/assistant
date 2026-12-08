package com.assistant.domain.retrieval

import com.assistant.domain.prompt.EvidenceSource
import com.assistant.domain.knowledge.RetrievalEligibility
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.residency.runWith
import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.prompt.EvidenceChunk
import com.assistant.domain.residency.ModelResidencyManager

data class RetrievedEvidence(
    val evidenceChunks: List<EvidenceChunk>,
    val chunksBySourceIndex: Map<Int, DocumentChunk>
)

/**
 * Embeds the query, runs [HybridRetrieval] over the chunks [RetrievalEligibility] allows (KI4), and numbers the results as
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
    private val config: RetrievalConfig = RetrievalConfig()
) : EvidenceSource {

    override suspend fun evidenceFor(query: String): List<EvidenceChunk> = execute(query).evidenceChunks

    private val hybridRetrieval = HybridRetrieval(keywordSearch = keywordSearch, config = config)

    suspend fun execute(query: String, limit: Int = config.topK): RetrievedEvidence {
        val embeddingModel = modelRepository.getInstalledModelsByRole(ModelRole.EMBEDDING).firstOrNull()
            ?: return RetrievedEvidence(emptyList(), emptyMap())

        val candidates = RetrievalEligibility.select(knowledgeRepository.getRetrievalCandidates(), embeddingModel.id)
        if (candidates.isEmpty()) return RetrievedEvidence(emptyList(), emptyMap())

        val embedBlock: suspend () -> FloatArray = { embeddingEngine.embed(listOf(query)).first() }
        val queryEmbedding = residencyManager.runWith(embeddingModel) { embedBlock() }

        val ranked = hybridRetrieval.retrieve(query, queryEmbedding, candidates, limit)

        val chunksBySourceIndex = mutableMapOf<Int, DocumentChunk>()
        val evidenceChunks = ranked.mapIndexed { index, chunk ->
            val sourceIndex = index + 1
            chunksBySourceIndex[sourceIndex] = chunk
            EvidenceChunk(sourceIndex = sourceIndex, title = chunk.attributionLabel(), text = chunk.text)
        }

        return RetrievedEvidence(evidenceChunks, chunksBySourceIndex)
    }
}
