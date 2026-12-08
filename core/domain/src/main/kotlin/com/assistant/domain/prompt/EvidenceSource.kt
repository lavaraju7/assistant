package com.assistant.domain.prompt

/**
 * Where prompt evidence comes from (PRAGMA_FINDINGS S5): a port, so interviews depend on "give me
 * evidence for this query", not on the retrieval implementation.
 */
fun interface EvidenceSource {
    /** Numbered evidence for [query]; empty when nothing clears the threshold. */
    suspend fun evidenceFor(query: String): List<EvidenceChunk>
}
