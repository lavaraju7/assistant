package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk

/**
 * Combines the semantic and keyword sides of retrieval (ARCHITECTURE.md section 10): top three
 * chunks by reciprocal rank fusion, dropped entirely if the best semantic similarity is below
 * [similarityThreshold] (tuned to 0.60f in M7 Task 9 based on measured bge-small separation).
 */
class HybridRetrieval(
    private val keywordSearch: KeywordSearch,
    private val semanticSearch: SemanticSearch = SemanticSearch(),
    private val similarityThreshold: Float = 0.60f
) {
    suspend fun retrieve(
        query: String,
        queryEmbedding: FloatArray,
        candidates: List<Pair<DocumentChunk, FloatArray>>,
        limit: Int = 3
    ): List<DocumentChunk> {
        if (candidates.isEmpty()) return emptyList()

        val semanticResults = semanticSearch.search(queryEmbedding, candidates, limit = 10)
        val bestSimilarity = semanticResults.maxOfOrNull { it.score } ?: 0f
        if (bestSimilarity < similarityThreshold) return emptyList()

        val keywordResults = keywordSearch.search(query, limit = 10)
        return ReciprocalRankFusion.fuse(
            semanticRanked = semanticResults.map { it.chunk },
            keywordRanked = keywordResults.map { it.chunk },
            limit = limit
        )
    }
}
