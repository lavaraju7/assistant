package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TakeawayTest {

    private fun strength(point: String, evidence: String = "q") = StrengthItem(point, evidence)
    private fun problem(point: String, evidence: String = "q", suggestion: String = "do this") =
        ProblemItem(point, evidence, "impact", suggestion)

    private fun report(
        dimensions: List<DimensionScore> = emptyList(),
        strengths: List<StrengthItem> = emptyList(),
        problems: List<ProblemItem> = emptyList(),
        notAssessable: List<String> = emptyList()
    ) = EvaluationReport(dimensions, strengths, problems, notAssessable = notAssessable)

    @Test
    fun atMostTwoStrengthsAreOfferedInTheOrderListed() {
        val t = Takeaways.of(report(strengths = listOf(strength("a"), strength("b"), strength("c"))))
        assertEquals(listOf("a", "b"), t.strengths.map { it.point })
    }

    @Test
    fun strengthsThatQuoteTheAnswerComeBeforeThoseThatDoNot() {
        val t = Takeaways.of(report(strengths = listOf(strength("a", ""), strength("b"), strength("c", ""), strength("d"))))
        assertEquals(listOf("b", "d"), t.strengths.map { it.point })
    }

    @Test
    fun blankStrengthsAreSkipped() {
        val t = Takeaways.of(report(strengths = listOf(strength(" "), strength("b"))))
        assertEquals(listOf("b"), t.strengths.map { it.point })
    }

    @Test
    fun noStrengthsGivesNoneRatherThanAnInventedOne() {
        assertTrue(Takeaways.of(report(problems = listOf(problem("p")))).strengths.isEmpty())
    }

    @Test
    fun theFirstProblemWithEvidenceIsTheOnePriority() {
        val t = Takeaways.of(report(problems = listOf(problem("a", evidence = ""), problem("b"), problem("c"))))
        assertEquals("b", t.priority?.point)
    }

    @Test
    fun withoutEvidenceTheFirstListedProblemIsTheOnePriority() {
        val t = Takeaways.of(report(problems = listOf(problem("a", ""), problem("b", ""))))
        assertEquals("a", t.priority?.point)
    }

    @Test
    fun aProblemWithNothingToDoAboutItIsNotThePriority() {
        val t = Takeaways.of(report(problems = listOf(problem("a", suggestion = " "), problem("b"))))
        assertEquals("b", t.priority?.point)
        assertNull(Takeaways.of(report(problems = listOf(problem("a", suggestion = "")))).priority)
    }

    @Test
    fun noProblemsMeansNoPriority() {
        assertNull(Takeaways.of(report(strengths = listOf(strength("a")))).priority)
    }

    @Test
    fun theWeakestScoredDimensionIsFoundAndTiesGoToTheFirstListed() {
        val t = Takeaways.of(report(dimensions = listOf(DimensionScore("clarity", 4), DimensionScore("structure", 2), DimensionScore("depth", 2))))
        assertEquals("structure", t.weakestDimensionKey)
    }

    @Test
    fun noWeakestDimensionWhenAllBandsAreEqualOrNothingIsScored() {
        assertNull(Takeaways.of(report(dimensions = listOf(DimensionScore("a", 3), DimensionScore("b", 3)))).weakestDimensionKey)
        assertNull(Takeaways.of(report(dimensions = listOf(DimensionScore("a", 3)), notAssessable = listOf("a"))).weakestDimensionKey)
    }

    @Test
    fun notAssessableDimensionsNeverCountAsWeakest() {
        val t = Takeaways.of(report(dimensions = listOf(DimensionScore("a", 1), DimensionScore("b", 4), DimensionScore("c", 3)), notAssessable = listOf("a")))
        assertEquals("c", t.weakestDimensionKey)
    }

    @Test
    fun anEmptyReportHasNothingToShow() {
        assertTrue(Takeaways.of(report()).isEmpty)
        assertTrue(Takeaways.of(report(dimensions = listOf(DimensionScore("a", 3), DimensionScore("b", 4)))).isEmpty.not())
    }
}
