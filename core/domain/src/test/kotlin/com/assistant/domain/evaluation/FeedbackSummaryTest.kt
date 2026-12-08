package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedbackSummaryTest {

    private fun report(vararg bands: Pair<String, Int>, notAssessable: List<String> = emptyList()) =
        EvaluationReport(dimensions = bands.map { (k, b) -> DimensionScore(k, b, listOf("q")) }, notAssessable = notAssessable)

    @Test
    fun meanIsOfScoredBandsRoundedToOneDecimal() {
        val summary = FeedbackSummaries.of(report("clarity" to 4, "structure" to 3, "grammar" to 4))!!
        assertEquals(3.7, summary.meanBand, 0.0)
        assertEquals(3, summary.scoredDimensions)
    }

    @Test
    fun notAssessableAndOutOfRangeDimensionsAreLeftOut() {
        val summary = FeedbackSummaries.of(
            report("clarity" to 5, "vocabulary" to 1, "broken" to 0, notAssessable = listOf("vocabulary"))
        )!!
        assertEquals(5.0, summary.meanBand, 0.0)
        assertEquals(1, summary.scoredDimensions)
    }

    @Test
    fun nothingScoredMeansNoHeadline() {
        assertNull(FeedbackSummaries.of(report("clarity" to 3, notAssessable = listOf("clarity"))))
        assertNull(FeedbackSummaries.of(report()))
    }

    @Test
    fun topDimensionIsTheHighestAndTiesGoToTheFirstListed() {
        assertEquals("structure", FeedbackSummaries.of(report("clarity" to 3, "structure" to 5, "depth" to 5))!!.topDimensionKey)
    }

    @Test
    fun verdictFollowsTheMeanBand() {
        assertEquals(FeedbackVerdict.STRONG, FeedbackSummaries.of(report("a" to 4, "b" to 4))!!.verdict)
        assertEquals(FeedbackVerdict.SOLID, FeedbackSummaries.of(report("a" to 3, "b" to 4))!!.verdict)
        assertEquals(FeedbackVerdict.DEVELOPING, FeedbackSummaries.of(report("a" to 2, "b" to 2))!!.verdict)
        assertEquals(FeedbackVerdict.EARLY, FeedbackSummaries.of(report("a" to 1, "b" to 2))!!.verdict)
    }
}
