package com.assistant.domain.knowledge

/** A stored chunk with the document facts retrieval needs (P2.6 Task 2, KI4). */
data class RetrievalCandidate(
    val embedded: EmbeddedChunk,
    val documentTitle: String,
    val documentStatus: DocumentStatus
)

/**
 * Which stored chunks retrieval may use (P2.6 Task 2, SPEC KI4, decision 76): only chunks of
 * `READY` documents embedded with the installed embedding model. Vectors from another model live
 * in a different space, so their documents need a re-index before they can be found again.
 */
object RetrievalEligibility {

    fun isRetrievable(candidate: RetrievalCandidate, installedEmbeddingModelId: String): Boolean =
        candidate.documentStatus == DocumentStatus.READY &&
            candidate.embedded.embeddingModelId == installedEmbeddingModelId

    /** The retrievable chunks, each carrying its document title for attribution. */
    fun select(
        candidates: List<RetrievalCandidate>,
        installedEmbeddingModelId: String
    ): List<Pair<DocumentChunk, FloatArray>> =
        candidates
            .filter { isRetrievable(it, installedEmbeddingModelId) }
            .map { it.embedded.chunk.copy(documentTitle = it.documentTitle) to it.embedded.embedding }

    /**
     * A ready document needs a re-index when any of its chunks was embedded with a model other
     * than the installed one. With no embedding model installed nothing is retrievable anyway, so
     * nothing is flagged.
     */
    fun needsReindex(
        status: DocumentStatus,
        chunkEmbeddingModelIds: Set<String>,
        installedEmbeddingModelId: String?
    ): Boolean =
        status == DocumentStatus.READY &&
            installedEmbeddingModelId != null &&
            chunkEmbeddingModelIds.any { it != installedEmbeddingModelId }
}
