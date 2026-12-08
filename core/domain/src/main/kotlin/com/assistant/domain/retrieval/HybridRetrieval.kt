package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk

/**
 * Combines the semantic and keyword sides of retrieval (ARCHITECTURE.md section 10): top three
 * chunks by reciprocal rank fusion, dropped entirely if the best semantic similarity is below
 * [similarityThreshold] (tuned to 0.60f in M7 Task 9 based on measured bge-small separation).
 * Keyword hits count only when they are among [candidates] (P2.6 Task 2, KI4): the full-text index
 * covers every stored chunk, including documents that are not ready or need a re-index, and the
 * candidate's own instance is used so its document title is kept.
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

        val candidatesByKey = candidates.associate { (chunk, _) -> chunk.key() to chunk }
        val keywordRanked = keywordSearch.search(query, limit = 10).mapNotNull { candidatesByKey[it.chunk.key()] }
        return ReciprocalRankFusion.fuse(
            semanticRanked = semanticResults.map { it.chunk },
            keywordRanked = keywordRanked,
            limit = limit
        )
    }
}

private fun DocumentChunk.key() = documentId to index
