package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk

/** Reciprocal rank fusion of the semantic and keyword ranked lists (ARCHITECTURE.md section 10). */
object ReciprocalRankFusion {
    private const val K = 60.0 // standard RRF constant

    fun fuse(semanticRanked: List<DocumentChunk>, keywordRanked: List<DocumentChunk>, limit: Int = 3): List<DocumentChunk> {
        val scores = mutableMapOf<String, Double>()
        val chunksById = mutableMapOf<String, DocumentChunk>()

        fun accumulate(ranked: List<DocumentChunk>) {
            ranked.forEachIndexed { index, chunk ->
                val id = chunkKey(chunk)
                chunksById[id] = chunk
                scores[id] = (scores[id] ?: 0.0) + 1.0 / (K + index + 1)
            }
        }
        accumulate(semanticRanked)
        accumulate(keywordRanked)

        return scores.entries
            .sortedByDescending { it.value }
            .take(limit)
            .mapNotNull { chunksById[it.key] }
    }

    private fun chunkKey(chunk: DocumentChunk) = "${chunk.documentId}:${chunk.index}"
}
