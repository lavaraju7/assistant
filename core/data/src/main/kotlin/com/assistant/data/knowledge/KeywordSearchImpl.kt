package com.assistant.data.knowledge

import com.assistant.data.db.dao.ChunkDao
import com.assistant.data.db.entity.ChunkEntity
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.retrieval.KeywordSearch
import com.assistant.domain.retrieval.ScoredChunk
import javax.inject.Inject
import javax.inject.Singleton

private val WORD_BOUNDARY = Regex("\\W+")

/**
 * Keyword side of hybrid retrieval over Room FTS4 (ARCHITECTURE.md section 10). FTS4 (unlike
 * FTS5) has no `bm25()` ranking function, so FTS MATCH is used only to pick the candidate set
 * (fast, indexed) and a simple term-frequency score - normalized by chunk length, the same idea
 * BM25's length normalization captures - ranks them in Kotlin.
 */
@Singleton
class KeywordSearchImpl @Inject constructor(
    private val chunkDao: ChunkDao
) : KeywordSearch {

    override suspend fun search(query: String, limit: Int): List<ScoredChunk> {
        val terms = query.lowercase().split(WORD_BOUNDARY).filter { it.length >= 2 }
        val ftsQuery = buildFtsQuery(terms)
        if (ftsQuery.isBlank()) return emptyList()

        // FTS4 returns matches in row order, not by relevance: fetch a wide set and rank here (O4).
        val candidates = chunkDao.searchFts(ftsQuery, limit = limit * CANDIDATE_FACTOR)
        return candidates
            .map { entity -> ScoredChunk(entity.toDocumentChunk(), termFrequencyScore(entity.text, terms)) }
            .sortedByDescending { it.score }
            .take(limit)
    }

    private companion object {
        const val CANDIDATE_FACTOR = 20
    }

    private fun buildFtsQuery(terms: List<String>): String =
        terms.joinToString(" OR ") { "\"${it.replace("\"", "")}\"" }

    private fun termFrequencyScore(text: String, terms: List<String>): Float {
        val words = text.lowercase().split(WORD_BOUNDARY).filter { it.isNotBlank() }
        if (words.isEmpty()) return 0f
        val termSet = terms.toSet()
        val hits = words.count { it in termSet }
        return hits.toFloat() / words.size
    }

    private fun ChunkEntity.toDocumentChunk() = DocumentChunk(
        documentId = documentId,
        index = chunkIndex,
        sectionTitle = sectionTitle,
        page = page,
        text = text
    )
}
