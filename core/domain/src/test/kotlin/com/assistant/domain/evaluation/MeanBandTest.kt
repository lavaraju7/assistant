package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** PRAGMA_FINDINGS G4: the interview report's average band, moved out of the ViewModel. */
class MeanBandTest {

    private fun record(vararg bands: Int, notAssessable: List<String> = emptyList()) = AssessmentRecord(
        id = "a", turnId = "t", kind = AssessmentKind.CONTENT, rubricId = "r", rubricVersion = "1", packId = "p",
        packVersion = "1", promptVersion = "1", modelId = "m", samplingParameters = "", evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(dimensions = bands.mapIndexed { i, b -> DimensionScore("d$i", b) }, notAssessable = notAssessable),
        createdAtMs = 0
    )

    @Test
    fun averagesEveryScoredDimensionAcrossRecords() {
        assertEquals(3.5, meanBand(listOf(record(2, 4), record(3, 5)))!!, 1e-9)
    }

    @Test
    fun recordsWithNothingScoredAddNothing() {
        assertEquals(4.0, meanBand(listOf(record(4), record(notAssessable = listOf("d0"))))!!, 1e-9)
    }

    @Test
    fun nothingScoredIsNull() {
        assertNull(meanBand(emptyList()))
        assertNull(meanBand(listOf(record(notAssessable = listOf("d0")))))
    }
}
