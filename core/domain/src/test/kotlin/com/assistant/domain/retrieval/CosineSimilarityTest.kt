package com.assistant.domain.retrieval

import org.junit.Assert.assertEquals
import org.junit.Test

class CosineSimilarityTest {

    @Test
    fun testIdenticalVectorsScoreOne() {
        val v = floatArrayOf(1f, 2f, 3f)
        assertEquals(1.0f, CosineSimilarity.of(v, v), 0.0001f)
    }

    @Test
    fun testOrthogonalVectorsScoreZero() {
        assertEquals(0.0f, CosineSimilarity.of(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 0.0001f)
    }

    @Test
    fun testOppositeVectorsScoreNegativeOne() {
        assertEquals(-1.0f, CosineSimilarity.of(floatArrayOf(1f, 0f), floatArrayOf(-1f, 0f)), 0.0001f)
    }

    @Test
    fun testZeroVectorReturnsZeroNotNaN() {
        val result = CosineSimilarity.of(floatArrayOf(0f, 0f), floatArrayOf(1f, 1f))
        assertEquals(0.0f, result, 0.0001f)
    }

    @Test
    fun testScaleInvariance() {
        val a = floatArrayOf(1f, 2f, 3f)
        val scaledA = floatArrayOf(2f, 4f, 6f)
        val b = floatArrayOf(3f, 1f, 2f)
        assertEquals(CosineSimilarity.of(a, b), CosineSimilarity.of(scaledA, b), 0.0001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testDimensionMismatchThrows() {
        CosineSimilarity.of(floatArrayOf(1f, 2f), floatArrayOf(1f))
    }
}
