package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk
import java.util.PriorityQueue

data class ScoredChunk(val chunk: DocumentChunk, val score: Float)

/** Brute-force cosine scan over chunk embeddings (ARCHITECTURE.md section 10): fine up to ~50k chunks. */
class SemanticSearch {
    /**
     * The [limit] most similar candidates, best first; equal scores keep candidate order. Keeps
     * only the current best [limit] in a heap and computes the query norm once (O3).
     */
    fun search(
        queryEmbedding: FloatArray,
        candidates: List<Pair<DocumentChunk, FloatArray>>,
        limit: Int = 10
    ): List<ScoredChunk> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()
        val query = CosineSimilarity.Query(queryEmbedding)

        // Head is the weakest kept result: lowest score, and the later candidate among equals.
        val weakestFirst = compareBy<IndexedValue<ScoredChunk>> { it.value.score }.thenByDescending { it.index }
        val best = PriorityQueue(limit + 1, weakestFirst)
        candidates.forEachIndexed { index, (chunk, embedding) ->
            best.add(IndexedValue(index, ScoredChunk(chunk, query.similarityTo(embedding))))
            if (best.size > limit) best.poll()
        }
        return best.sortedWith(compareByDescending<IndexedValue<ScoredChunk>> { it.value.score }.thenBy { it.index })
            .map { it.value }
    }
}
