package com.assistant.data.knowledge

import com.assistant.domain.knowledge.RetrievalCandidate

/**
 * Keeps the decoded retrieval candidates (every passage with its embedding) between chat
 * questions, so each question no longer re-reads and re-decodes the whole library
 * (PRAGMA_FINDINGS O2).
 *
 * [invalidate] must be called on every change to passages or documents. A load that overlaps an
 * invalidation is returned to its caller but not kept, so a stale list is never cached.
 */
class RetrievalCandidateCache(
    private val load: suspend () -> List<RetrievalCandidate>
) {
    private val lock = Any()
    private var cached: List<RetrievalCandidate>? = null
    private var generation = 0L

    suspend fun get(): List<RetrievalCandidate> {
        val startedAt = synchronized(lock) {
            cached?.let { return it }
            generation
        }
        val loaded = load()
        synchronized(lock) {
            if (generation == startedAt) cached = loaded
        }
        return loaded
    }

    fun invalidate() {
        synchronized(lock) {
            generation++
            cached = null
        }
    }
}
