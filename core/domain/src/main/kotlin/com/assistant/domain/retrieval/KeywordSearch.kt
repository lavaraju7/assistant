package com.assistant.domain.retrieval

/** Port for the keyword side of hybrid retrieval; implemented in :core:data over Room FTS4 (BM25-style rank). */
fun interface KeywordSearch {
    suspend fun search(query: String, limit: Int): List<ScoredChunk>
}
