package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk

data class ScoredChunk(val chunk: DocumentChunk, val score: Float)

/** Brute-force cosine scan over chunk embeddings (ARCHITECTURE.md section 10): fine up to ~50k chunks. */
class SemanticSearch {
    fun search(
        queryEmbedding: FloatArray,
        candidates: List<Pair<DocumentChunk, FloatArray>>,
        limit: Int = 10
    ): List<ScoredChunk> {
        return candidates
            .map { (chunk, embedding) -> ScoredChunk(chunk, CosineSimilarity.of(queryEmbedding, embedding)) }
            .sortedByDescending { it.score }
            .take(limit)
    }
}
