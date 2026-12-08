package com.assistant.domain.retrieval

/**
 * The one place retrieval's tuning lives (PRAGMA_FINDINGS S7, ARCHITECTURE.md section 10).
 *
 * @property similarityThreshold below this best semantic similarity nothing is returned; 0.60 was
 *   tuned in M7 Task 9 on measured bge-small separation (decision 76 keeps it).
 * @property topK how many passages go into the prompt.
 * @property fanOut how many semantic and keyword hits each side contributes before fusion.
 */
data class RetrievalConfig(
    val similarityThreshold: Float = 0.60f,
    val topK: Int = 3,
    val fanOut: Int = 10
) {
    init {
        require(similarityThreshold in 0f..1f) { "similarityThreshold must be in 0..1" }
        require(topK > 0 && fanOut >= topK) { "need 0 < topK <= fanOut" }
    }
}
