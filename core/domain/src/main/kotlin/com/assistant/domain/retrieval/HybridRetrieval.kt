package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk

/**
 * Combines the semantic and keyword sides of retrieval (ARCHITECTURE.md section 10): the top
 * [RetrievalConfig.topK] chunks by reciprocal rank fusion, dropped entirely if the best semantic similarity is below
 * [RetrievalConfig.similarityThreshold].
 * Keyword hits count only when they are among [candidates] (P2.6 Task 2, KI4): the full-text index
 * covers every stored chunk, including documents that are not ready or need a re-index, and the
 * candidate's own instance is used so its document title is kept.
 */
class HybridRetrieval(
    private val keywordSearch: KeywordSearch,
    private val semanticSearch: SemanticSearch = SemanticSearch(),
    private val config: RetrievalConfig = RetrievalConfig()
) {
    suspend fun retrieve(
        query: String,
        queryEmbedding: FloatArray,
        candidates: List<Pair<DocumentChunk, FloatArray>>,
        limit: Int = config.topK
    ): List<DocumentChunk> {
        if (candidates.isEmpty()) return emptyList()

        val semanticResults = semanticSearch.search(queryEmbedding, candidates, limit = config.fanOut)
        val bestSimilarity = semanticResults.maxOfOrNull { it.score } ?: 0f
        if (bestSimilarity < config.similarityThreshold) return emptyList()

        val candidatesByKey = candidates.associate { (chunk, _) -> chunk.key() to chunk }
        val keywordRanked = keywordSearch.search(query, limit = config.fanOut).mapNotNull { candidatesByKey[it.chunk.key()] }
        return ReciprocalRankFusion.fuse(
            semanticRanked = semanticResults.map { it.chunk },
            keywordRanked = keywordRanked,
            limit = limit
        )
    }
}

private fun DocumentChunk.key() = documentId to index
