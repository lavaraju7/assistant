package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk
import org.junit.Assert.assertEquals
import org.junit.Test

class SemanticSearchTest {

    private fun chunk(index: Int) = DocumentChunk("doc-1", index, null, null, "chunk $index")

    @Test
    fun testRanksClosestVectorFirst() {
        val query = floatArrayOf(1f, 0f, 0f)
        val candidates = listOf(
            chunk(0) to floatArrayOf(0f, 1f, 0f),   // orthogonal: 0.0
            chunk(1) to floatArrayOf(1f, 0f, 0f),   // identical: 1.0
            chunk(2) to floatArrayOf(0.7f, 0.7f, 0f) // partial: ~0.707
        )

        val results = SemanticSearch().search(query, candidates)

        assertEquals(1, results[0].chunk.index)
        assertEquals(2, results[1].chunk.index)
        assertEquals(0, results[2].chunk.index)
    }

    @Test
    fun testRespectsLimit() {
        val query = floatArrayOf(1f, 0f)
        val candidates = (0..9).map { chunk(it) to floatArrayOf(1f, 0f) }

        val results = SemanticSearch().search(query, candidates, limit = 3)

        assertEquals(3, results.size)
    }

    @Test
    fun testEmptyCandidatesReturnsEmpty() {
        val results = SemanticSearch().search(floatArrayOf(1f, 0f), emptyList())
        assertEquals(0, results.size)
    }

    @Test
    fun equalScoresKeepCandidateOrderWhenTrimmedToTheLimit() {
        val query = floatArrayOf(1f, 0f)
        val candidates = (0..9).map { chunk(it) to floatArrayOf(1f, 0f) } +
            listOf(chunk(10) to floatArrayOf(0f, 1f))

        val results = SemanticSearch().search(query, candidates, limit = 3)

        assertEquals(listOf(0, 1, 2), results.map { it.chunk.index })
    }

    @Test
    fun scoresMatchCosineSimilarity() {
        val query = floatArrayOf(0.3f, -0.8f, 0.5f)
        val vector = floatArrayOf(0.9f, 0.1f, -0.4f)
        val result = SemanticSearch().search(query, listOf(chunk(0) to vector)).single()
        assertEquals(CosineSimilarity.of(query, vector), result.score, 0f)
    }
}
