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

    /** A query vector with its norm computed once, for scoring many candidates (O3). */
    class Query(private val vector: FloatArray) {
        private val norm: Double = sqrt(vector.fold(0.0) { sum, x -> sum + x * x })

        fun similarityTo(candidate: FloatArray): Float {
            require(vector.size == candidate.size) { "Vector dimension mismatch: ${vector.size} vs ${candidate.size}" }
            var dot = 0.0
            var candidateNorm = 0.0
            for (i in vector.indices) {
                dot += vector[i] * candidate[i]
                candidateNorm += candidate[i] * candidate[i]
            }
            if (norm == 0.0 || candidateNorm == 0.0) return 0f
            return (dot / (norm * sqrt(candidateNorm))).toFloat()
        }
    }
}
