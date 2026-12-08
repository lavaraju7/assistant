package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridRetrievalTest {

    private fun chunk(index: Int, text: String = "chunk $index") = DocumentChunk("doc-1", index, null, null, text)

    private class FakeKeywordSearch(private val results: List<ScoredChunk>) : KeywordSearch {
        override suspend fun search(query: String, limit: Int): List<ScoredChunk> = results.take(limit)
    }

    @Test
    fun testBelowThresholdSimilarityReturnsEmpty() = runTest {
        val retrieval = HybridRetrieval(keywordSearch = FakeKeywordSearch(emptyList()), config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.9f))
        val candidates = listOf(chunk(0) to floatArrayOf(0f, 1f)) // orthogonal to the query -> similarity 0.0

        val result = retrieval.retrieve("query", floatArrayOf(1f, 0f), candidates)

        assertTrue(result.isEmpty())
    }

    @Test
    fun testAboveThresholdFusesSemanticAndKeywordResults() = runTest {
        val semanticTop = chunk(0, "semantic match")
        val keywordOnly = chunk(5, "keyword match")
        val retrieval = HybridRetrieval(
            keywordSearch = FakeKeywordSearch(listOf(ScoredChunk(keywordOnly, 1f))),
            config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.5f)
        )
        val candidates = listOf(semanticTop to floatArrayOf(1f, 0f), keywordOnly to floatArrayOf(0f, 1f))

        val result = retrieval.retrieve("query", floatArrayOf(1f, 0f), candidates)

        assertEquals(setOf(0, 5), result.map { it.index }.toSet())
    }

    @Test
    fun testNoCandidatesReturnsEmpty() = runTest {
        val retrieval = HybridRetrieval(keywordSearch = FakeKeywordSearch(emptyList()))
        val result = retrieval.retrieve("query", floatArrayOf(1f, 0f), emptyList())
        assertTrue(result.isEmpty())
    }

    @Test
    fun testRespectsResultLimit() = runTest {
        val candidates = (0..9).map { chunk(it) to floatArrayOf(1f, 0f) }
        val retrieval = HybridRetrieval(keywordSearch = FakeKeywordSearch(emptyList()), config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.1f))

        val result = retrieval.retrieve("query", floatArrayOf(1f, 0f), candidates, limit = 3)

        assertEquals(3, result.size)
    }

    @Test
    fun keywordHitsOutsideTheCandidatesAreIgnored() = runTest {
        val semanticTop = chunk(0, "semantic match")
        val notACandidate = DocumentChunk("other-doc", 3, null, null, "keyword match")
        val retrieval = HybridRetrieval(
            keywordSearch = FakeKeywordSearch(listOf(ScoredChunk(notACandidate, 1f))),
            config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.5f)
        )

        val result = retrieval.retrieve("query", floatArrayOf(1f, 0f), listOf(semanticTop to floatArrayOf(1f, 0f)))

        assertEquals(listOf(semanticTop), result)
    }

    @Test
    fun aKeywordHitUsesTheCandidateInstanceSoItKeepsItsDocumentTitle() = runTest {
        val titled = chunk(4, "keyword match").copy(documentTitle = "Guide")
        val fromIndex = chunk(4, "keyword match") // the full-text index has no titles
        val retrieval = HybridRetrieval(
            keywordSearch = FakeKeywordSearch(listOf(ScoredChunk(fromIndex, 1f))),
            config = com.assistant.domain.retrieval.RetrievalConfig(similarityThreshold = 0.5f)
        )

        val result = retrieval.retrieve("query", floatArrayOf(1f, 0f), listOf(titled to floatArrayOf(1f, 0f)))

        assertEquals("Guide", result.single().documentTitle)
    }
}
