package com.assistant.domain.interview

import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScoreClosedQuestionUseCaseTest {

    private fun content(confidence: AssessmentConfidence, vararg bands: Int) = AssessmentRecord(
        id = "a", turnId = "t", kind = AssessmentKind.CONTENT, rubricId = "r", rubricVersion = "1",
        packId = "p", packVersion = "1", promptVersion = "1", modelId = "m", samplingParameters = "{}",
        evidence = emptyList(), confidence = confidence,
        report = EvaluationReport(dimensions = bands.mapIndexed { i, b -> DimensionScore("d$i", b) }, exerciseId = "e"),
        createdAtMs = 0
    )

    @Test
    fun theMeanBandIsRoundedHalfUp() {
        assertEquals(4, ScoreClosedQuestionUseCase.adaptiveBandOf(content(AssessmentConfidence.MEDIUM, 3, 4)))
        assertEquals(3, ScoreClosedQuestionUseCase.adaptiveBandOf(content(AssessmentConfidence.HIGH, 3, 3, 4)))
    }

    @Test
    fun lowConfidenceNeverMovesDifficulty() {
        assertNull(ScoreClosedQuestionUseCase.adaptiveBandOf(content(AssessmentConfidence.LOW, 5, 5)))
    }

    @Test
    fun noDimensionsGiveNoBand() {
        assertNull(ScoreClosedQuestionUseCase.adaptiveBandOf(content(AssessmentConfidence.HIGH)))
    }

    @Test
    fun outcomeNamesWhichCallFailed() {
        val record = content(AssessmentConfidence.HIGH, 3)
        assertEquals(ScoreClosedQuestionUseCase.Outcome.BOTH_SCORED, ScoreClosedQuestionUseCase.Result(record, record).outcome)
        assertEquals(ScoreClosedQuestionUseCase.Outcome.CONTENT_FAILED, ScoreClosedQuestionUseCase.Result(null, record).outcome)
        assertEquals(ScoreClosedQuestionUseCase.Outcome.COMMUNICATION_FAILED, ScoreClosedQuestionUseCase.Result(record, null).outcome)
        assertEquals(ScoreClosedQuestionUseCase.Outcome.BOTH_FAILED, ScoreClosedQuestionUseCase.Result(null, null).outcome)
    }

    @Test
    fun scenarioModeOffersTheTechnicalPacks() {
        assertEquals(InterviewPacks.eligibleFor(InterviewMode.TECHNICAL), InterviewPacks.eligibleFor(InterviewMode.SCENARIO))
        assertEquals(listOf(InterviewPacks.LEADERSHIP), InterviewPacks.eligibleFor(InterviewMode.BEHAVIOURAL))
    }
}
