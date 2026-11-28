package com.assistant.domain.retrieval

import kotlin.math.sqrt

/** Brute-force cosine similarity (ARCHITECTURE.md section 10); embeddings are L2-normalized already, but this works regardless. */
object CosineSimilarity {
    fun of(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Vector dimension mismatch: ${a.size} vs ${b.size}" }

        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        if (normA == 0.0 || normB == 0.0) return 0f
        return (dot / (sqrt(normA) * sqrt(normB))).toFloat()
    }
}
