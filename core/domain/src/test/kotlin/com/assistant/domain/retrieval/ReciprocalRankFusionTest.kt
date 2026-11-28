package com.assistant.domain.retrieval

import com.assistant.domain.knowledge.DocumentChunk
import org.junit.Assert.assertEquals
import org.junit.Test

class ReciprocalRankFusionTest {

    private fun chunk(index: Int) = DocumentChunk("doc-1", index, null, null, "chunk $index")

    private val a = chunk(0)
    private val b = chunk(1)
    private val c = chunk(2)
    private val d = chunk(3)

    @Test
    fun testFusedRankingMatchesHandComputedRrfScores() {
        // semantic: A, B, C, D (ranks 0-3); keyword: B, D (ranks 0-1).
        // RRF (k=60): A=1/61=.01639, B=1/62+1/61=.03252, C=1/63=.01587, D=1/64+1/62=.03175
        // Expected order: B > D > A > C.
        val semantic = listOf(a, b, c, d)
        val keyword = listOf(b, d)

        val fused = ReciprocalRankFusion.fuse(semantic, keyword, limit = 4)

        assertEquals(listOf(b.index, d.index, a.index, c.index), fused.map { it.index })
    }

    @Test
    fun testLimitTruncatesToTopN() {
        val semantic = listOf(a, b, c, d)
        val keyword = listOf(b, d)

        val fused = ReciprocalRankFusion.fuse(semantic, keyword, limit = 3)

        assertEquals(3, fused.size)
        assertEquals(listOf(b.index, d.index, a.index), fused.map { it.index })
    }

    @Test
    fun testKeywordOnlyChunkIsIncludedByUnionNotIntersection() {
        val keywordOnly = chunk(99)
        val semantic = listOf(a)
        val keyword = listOf(keywordOnly)

        val fused = ReciprocalRankFusion.fuse(semantic, keyword, limit = 3)

        assertEquals(setOf(a.index, 99), fused.map { it.index }.toSet())
    }

    @Test
    fun testEmptyListsProduceEmptyResult() {
        assertEquals(0, ReciprocalRankFusion.fuse(emptyList(), emptyList()).size)
    }
}
