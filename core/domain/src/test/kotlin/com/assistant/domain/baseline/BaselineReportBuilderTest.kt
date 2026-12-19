package com.assistant.domain.baseline

import com.assistant.domain.common.FocusArea
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.speech.metrics.AcousticMetrics
import com.assistant.domain.speech.metrics.FluencyMetrics
import com.assistant.domain.speech.metrics.LoudnessMetrics
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.PaceMetrics
import com.assistant.domain.speech.metrics.PauseMetrics
import com.assistant.domain.speech.metrics.SpeechReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineReportBuilderTest {

    private val round = BaselineRound(
        BaselineTasks.ALL.mapIndexed { i, t -> ExerciseAttempt("a$i", t.id, "practice-r$i", 1000L + i) },
        completedAt = 1004L
    )

    private fun speech(
        wpm: Double = 140.0,
        fillersPer100: Double = 1.0,
        confidence: MetricConfidence = MetricConfidence.HIGH
    ) = SpeechReport(
        pace = Measured(PaceMetrics(60.0, 55.0, 120, wpm, wpm + 10, emptyList(), 0.1, wpm - 10, wpm + 10, 5.0), confidence),
        pauses = Measured(PauseMetrics(5, 400.0, 900, 5.0, 0.1, 3, 2, 0, emptyList()), confidence),
        fluency = Measured(FluencyMetrics(2, 0, 0, 0, 2.0, fillersPer100, emptyList()), confidence),
        acoustics = Measured(AcousticMetrics(null, LoudnessMetrics(-20.0, 3.0, -35.0, -12.0), 200.0, 0.3, emptyList()), confidence),
        observations = emptyList(), positives = emptyList(), improvementAreas = emptyList()
    )

    private fun assessment(bands: Map<String, Int>, confidence: AssessmentConfidence = AssessmentConfidence.MEDIUM, notAssessable: List<String> = emptyList()) =
        AssessmentRecord(
            id = "as", turnId = "t", kind = AssessmentKind.COMMUNICATION, rubricId = "r", rubricVersion = "1", packId = "p",
            packVersion = "1", promptVersion = "1", modelId = "m", samplingParameters = "{}", evidence = emptyList(),
            confidence = confidence,
            report = EvaluationReport(bands.map { (k, b) -> DimensionScore(k, b) }, notAssessable = notAssessable),
            createdAtMs = 1
        )

    private fun results(
        speechFor: (Int) -> SpeechReport? = { speech() },
        assessmentFor: (Int) -> AssessmentRecord? = { null }
    ) = BaselineTasks.ALL.mapIndexed { i, t -> BaselineTaskResult(t, speechFor(i), assessmentFor(i)) }

    private fun ready(results: List<BaselineTaskResult>) = BaselineReportBuilder.build(round, results) as BaselineReport.Ready

    @Test
    fun nothingIsRankedUntilAllFiveTasksHaveResults() {
        val partial = results().drop(1)
        val report = BaselineReportBuilder.build(round, partial) as BaselineReport.NotEnoughData
        assertEquals(listOf(BaselineTasks.ALL.first().id), report.missingTaskIds)
    }

    @Test
    fun aCleanBaselineHasNoWeaknessButSaysItWasMeasured() {
        val report = ready(results())
        assertTrue(report.measured.isEmpty())
        assertTrue(report.measuredPossible)
        assertEquals(5, report.recordingsMeasured)
        assertFalse("nothing was evaluated, so the AI list says so", report.aiPossible)
        assertEquals(1004L, report.completedAt)
    }

    // --- measured ---

    @Test
    fun manyFillersAreListedFromTheMedianOfTheRecordings() {
        val fillers = listOf(9.0, 7.0, 6.0, 0.5, 0.2) // median 6.0
        val report = ready(results(speechFor = { speech(fillersPer100 = fillers[it]) }))
        val weak = report.measured.single()
        assertEquals(MeasuredWeaknessKind.FILLER_WORDS, weak.kind)
        assertEquals(6.0, weak.value, 1e-9)
        assertEquals(FocusArea.DELIVERY, weak.area)
        assertEquals(5, weak.tasksCounted)
    }

    @Test
    fun oneBadRecordingAmongFiveIsNotAWeakness() {
        val report = ready(results(speechFor = { speech(fillersPer100 = if (it == 0) 20.0 else 1.0) }))
        assertTrue(report.measured.isEmpty())
    }

    @Test
    fun aFastOrSlowMedianPaceIsListed() {
        assertEquals(MeasuredWeaknessKind.PACE_TOO_FAST, ready(results(speechFor = { speech(wpm = 185.0) })).measured.single().kind)
        assertEquals(MeasuredWeaknessKind.PACE_TOO_SLOW, ready(results(speechFor = { speech(wpm = 95.0) })).measured.single().kind)
        assertTrue(ready(results(speechFor = { speech(wpm = 150.0) })).measured.isEmpty())
    }

    @Test
    fun weaknessesAreOrderedByHowFarPastTheirLimit() {
        val report = ready(results(speechFor = { speech(wpm = 210.0, fillersPer100 = 6.0) }))
        assertEquals(listOf(MeasuredWeaknessKind.PACE_TOO_FAST, MeasuredWeaknessKind.FILLER_WORDS), report.measured.map { it.kind })
    }

    @Test
    fun lowConfidenceRecordingsAreLeftOutAndTooFewMeansNoMeasuredClaim() {
        val report = ready(results(speechFor = { if (it < 3) speech(fillersPer100 = 12.0, confidence = MetricConfidence.LOW) else speech(fillersPer100 = 12.0) }))
        assertEquals(2, report.recordingsMeasured)
        assertFalse(report.measuredPossible)
        assertTrue("nothing claimed from two recordings", report.measured.isEmpty())
    }

    @Test
    fun aMissingSpeechReportCountsAsNotMeasured() {
        val report = ready(results(speechFor = { if (it == 0) null else speech(fillersPer100 = 9.0) }))
        assertEquals(4, report.recordingsMeasured)
        assertEquals(4, report.measured.single().tasksCounted)
    }

    // --- AI-judged ---

    @Test
    fun aDimensionWithLowBandsAcrossAllFiveTasksIsListedAsAnOpinionWithMediumConfidence() {
        val report = ready(results(assessmentFor = { assessment(mapOf("storytelling" to 2, "clarity" to 4)) }))
        val weak = report.aiJudged.single()
        assertEquals("storytelling", weak.dimensionKey)
        assertEquals(FocusArea.STORYTELLING, weak.area)
        assertEquals(2.0, weak.meanBand, 1e-9)
        assertEquals(5, weak.tasksScored)
        assertEquals(AssessmentConfidence.MEDIUM, weak.confidence)
        assertTrue(report.aiPossible)
    }

    @Test
    fun aiWeaknessesAreRankedLowestFirstAndNeverHighConfidence() {
        val report = ready(results(assessmentFor = {
            assessment(mapOf("grammar" to 3, "vocabulary" to 2, "clarity" to 3), confidence = AssessmentConfidence.HIGH)
        }))
        assertEquals(listOf("vocabulary", "clarity", "grammar"), report.aiJudged.map { it.dimensionKey })
        assertTrue(report.aiJudged.none { it.confidence == AssessmentConfidence.HIGH })
    }

    @Test
    fun aLowConfidenceAssessmentLowersTheOpinionsConfidence() {
        val report = ready(results(assessmentFor = {
            assessment(mapOf("grammar" to 2), confidence = if (it == 2) AssessmentConfidence.LOW else AssessmentConfidence.MEDIUM)
        }))
        assertEquals(AssessmentConfidence.LOW, report.aiJudged.single().confidence)
    }

    @Test
    fun aDimensionScoredInFewerThanThreeTasksIsNotListedAndFewEvaluationsSayNotPossible() {
        val twoOnly = ready(results(assessmentFor = { if (it < 2) assessment(mapOf("grammar" to 1)) else null }))
        assertTrue(twoOnly.aiJudged.isEmpty())
        assertFalse(twoOnly.aiPossible)

        val dimensionInTwo = ready(results(assessmentFor = { assessment(if (it < 2) mapOf("grammar" to 1, "clarity" to 4) else mapOf("clarity" to 4)) }))
        assertTrue("grammar was scored twice only", dimensionInTwo.aiJudged.isEmpty())
        assertTrue(dimensionInTwo.aiPossible)
    }

    @Test
    fun notAssessableAndOutOfRangeBandsAreSkipped() {
        val report = ready(results(assessmentFor = { assessment(mapOf("grammar" to 1, "vocabulary" to 0), notAssessable = listOf("grammar")) }))
        assertTrue(report.aiJudged.isEmpty())
    }

    @Test
    fun aDimensionOutsideEveryAreaIsIgnored() {
        val report = ready(results(assessmentFor = { assessment(mapOf("something_else" to 1)) }))
        assertTrue(report.aiJudged.isEmpty())
    }

    @Test
    fun theSameInputGivesTheSameReport() {
        val input = results(speechFor = { speech(fillersPer100 = 8.0, wpm = 180.0) }, assessmentFor = { assessment(mapOf("grammar" to 2, "clarity" to 2)) })
        assertEquals(ready(input), ready(input))
    }

    @Test
    fun earlyMeasuresAreMediansOfTheRecordingsMeasuredSoFar() {
        val two = BaselineTasks.ALL.take(3).mapIndexed { i, t ->
            BaselineTaskResult(t, if (i == 2) null else speech(wpm = 120.0 + i * 20, fillersPer100 = 2.0 + i * 2), null)
        }
        val early = BaselineReportBuilder.early(two)!!
        assertEquals(3, early.tasksRecorded)
        assertEquals(2, early.tasksMeasured)
        assertEquals(130.0, early.medianWpm, 0.001)
        assertEquals(3.0, early.medianFillersPer100Words, 0.001)
    }

    @Test
    fun noEarlyMeasuresWhenNothingCouldBeMeasured() {
        val unclear = listOf(BaselineTaskResult(BaselineTasks.ALL[0], speech(confidence = MetricConfidence.LOW), null))
        assertEquals(null, BaselineReportBuilder.early(unclear))
        assertEquals(null, BaselineReportBuilder.early(emptyList()))
    }

    @Test
    fun aReportWithAnswersStillToReviewIsMarkedIncomplete() {
        val twoReviewed = ready(results(assessmentFor = { if (it < 2) assessment(mapOf("clarity" to 3)) else null }))
        assertEquals(3, twoReviewed.aiReviewsMissing)
        assertTrue(!twoReviewed.isFullyReviewed)
        val allReviewed = ready(results(assessmentFor = { assessment(mapOf("clarity" to 3)) }))
        assertTrue(allReviewed.isFullyReviewed)
    }
}
