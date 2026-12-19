package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryDimensionsTest {

    private val rubric = BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics.first()

    private fun record(mode: AnswerMode) = AssessmentRecord(
        id = "a1",
        turnId = "t1",
        kind = AssessmentKind.COMMUNICATION,
        rubricId = rubric.id,
        rubricVersion = rubric.version,
        packId = "p",
        packVersion = "1",
        promptVersion = "1",
        modelId = "m",
        samplingParameters = "{}",
        evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(
            dimensions = listOf(DimensionScore("articulation", 2), DimensionScore("clarity", 4)),
            notAssessable = listOf("Pronunciation", "storytelling")
        ),
        createdAtMs = 0L,
        answerMode = mode
    )

    @Test
    fun aSpokenAnswerKeepsTheWholeRubric() {
        assertSame(rubric, DeliveryDimensions.rubricFor(rubric, AnswerMode.SPOKEN))
    }

    @Test
    fun aTextAnswerLosesOnlyTheDeliveryDimensions() {
        val text = DeliveryDimensions.rubricFor(rubric, AnswerMode.TEXT)

        assertEquals(rubric.dimensions.map { it.key } - "articulation", text.dimensions.map { it.key })
        assertEquals(rubric.id, text.id)
        assertEquals(rubric.version, text.version)
    }

    @Test
    fun theStoryRubricRatesNoDeliveryDimension() {
        assertTrue(StoryRubric.RUBRIC.dimensions.none { DeliveryDimensions.isDelivery(it.key) })
    }

    @Test
    fun aTextAssessmentIsShownWithoutADeliveryRatingEvenIfAnOldOneHadIt() {
        val shown = DeliveryDimensions.forDisplay(record(AnswerMode.TEXT))

        assertEquals(listOf("clarity"), shown.report.dimensions.map { it.key })
        assertEquals(listOf("storytelling"), shown.report.notAssessable)
    }

    @Test
    fun aSpokenAssessmentIsShownAsStored() {
        val spoken = record(AnswerMode.SPOKEN)
        assertSame(spoken, DeliveryDimensions.forDisplay(spoken))
    }
}
