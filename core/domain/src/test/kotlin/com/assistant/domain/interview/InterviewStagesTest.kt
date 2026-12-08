package com.assistant.domain.interview

import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterviewStagesTest {

    @Test
    fun probesFollowTheFixedOrderAndEnd() {
        assertEquals(DeepDiveProbe.CONTEXT, DeepDiveProbe.next(emptyList()))
        assertEquals(DeepDiveProbe.DECISIONS, DeepDiveProbe.next(listOf(DeepDiveProbe.CONTEXT, DeepDiveProbe.ROLE)))
        assertNull(DeepDiveProbe.next(DeepDiveProbe.entries))
    }

    @Test
    fun outlineJoinsFilledSectionsInOrder() {
        val joined = SystemDesignOutline.join(mapOf("Scale" to " 10k rps ", "Requirements" to "Store payments", "Data" to "  "))
        assertEquals("Requirements:\nStore payments\n\nScale:\n10k rps", joined)
    }

    @Test
    fun codingAnswerKeepsCodeAsText() {
        assertEquals("Use a hash map.", CodingAnswer.join(" Use a hash map. ", "   "))
        assertEquals("Use a hash map.\n\nCode:\n```\nfun f() = 1\n```", CodingAnswer.join("Use a hash map.", "fun f() = 1\n"))
    }

    private fun content(vararg bands: Pair<String, Int>, notAssessable: List<String> = emptyList()) = AssessmentRecord(
        id = "a", turnId = "t", kind = AssessmentKind.CONTENT, rubricId = "r", rubricVersion = "1", packId = "p",
        packVersion = "1", promptVersion = "1", modelId = "m", samplingParameters = "{}", evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(dimensions = bands.map { (k, b) -> DimensionScore(k, b, listOf("q")) }, notAssessable = notAssessable),
        createdAtMs = 1L
    )

    @Test
    fun carryOverNamesUpToThreeWeakestDimensions() {
        val note = CarryOver.note(listOf(
            content("depth" to 2, "trade_off_analysis" to 1, "completeness" to 3, "technical_correctness" to 3, "clarity" to 5),
            content("depth" to 2, "skipped" to 1, notAssessable = listOf("skipped"))
        ))!!
        assertTrue(note.contains("trade off analysis (1.0 of 5), depth (2.0 of 5), completeness (3.0 of 5)"))
        assertTrue(!note.contains("technical correctness") && !note.contains("clarity") && !note.contains("skipped"))
    }

    @Test
    fun noCarryOverWhenEverythingIsAboveThree() {
        assertNull(CarryOver.note(listOf(content("depth" to 4))))
        assertNull(CarryOver.note(emptyList()))
    }

    @Test
    fun aSingleInterviewIsOneStage() {
        val state = InterviewState(mode = InterviewMode.TECHNICAL, topic = "Go", packId = "p", packVersion = "1", targetQuestionCount = 3)
        assertEquals(1, state.effectiveStages.size)
        assertEquals(3, state.currentStage.questionCount)
        assertEquals(false, state.isLoop)
    }

    @Test
    fun loopTemplatesUseKnownPacksAndCountQuestions() {
        val known = setOf("pack-technical-interview", "pack-system-design-interview", "pack-senior-engineer-interview", "pack-leadership-communication")
        LoopCatalog.ALL.forEach { loop -> assertTrue(loop.stages.all { it.packId in known }) }
        assertEquals(5, LoopCatalog.SOFTWARE_ENGINEER.questionCount)
        assertEquals(StageKind.DEEP_DIVE, LoopCatalog.SENIOR_LEAD.stages.first().kind)
    }
}
