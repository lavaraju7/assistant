package com.assistant.domain.learning

import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillIntakeTest {

    private val day = ReviewCard.DAY_MS
    private var now = 10 * day
    private val repo = FakeLearningRepository()
    private val intake = SkillIntake(repo) { now }
    private val names = mapOf("clarity" to "Clarity", "depth" to "Depth")

    private fun assessment(
        id: String,
        bands: Map<String, Int>,
        kind: AssessmentKind = AssessmentKind.COMMUNICATION,
        notAssessable: List<String> = emptyList()
    ) = AssessmentRecord(
        id = id,
        turnId = "",
        kind = kind,
        rubricId = "r", rubricVersion = "1", packId = "p", packVersion = "1", promptVersion = "1",
        modelId = "m", samplingParameters = "{}",
        evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(
            dimensions = bands.map { (key, band) -> DimensionScore(key, band, listOf("quote for $key in $id")) },
            notAssessable = notAssessable
        ),
        createdAtMs = now
    )

    @Test
    fun oneAssessmentRecordsOneObservationPerScoredDimensionAndLeavesSkillsProvisional() = runTest {
        val summary = intake.record(assessment("a1", mapOf("clarity" to 4, "depth" to 2)), "s1", names)

        assertEquals(2, summary.observationsRecorded)
        assertEquals(2, repo.observations.size)
        val clarity = repo.skills.value.getValue("clarity")
        assertEquals("Clarity", clarity.name)
        assertEquals(SkillCategory.COMMUNICATION, clarity.category)
        // Hard Rule 6: one response never sets a level.
        assertTrue(clarity.isProvisional)
        assertNull(clarity.level)
        assertEquals("quote for clarity in a1", repo.observations.first { it.skillId == "clarity" }.evidence)
    }

    @Test
    fun notAssessableAndOutOfRangeDimensionsAreSkipped() = runTest {
        intake.record(
            assessment("a1", mapOf("clarity" to 4, "depth" to 0, "grammar" to 3), notAssessable = listOf("grammar")),
            "s1", names
        )
        assertEquals(listOf("clarity"), repo.observations.map { it.skillId })
    }

    @Test
    fun contentAssessmentsFeedInterviewContentSkills() = runTest {
        intake.record(assessment("a1", mapOf("depth" to 3), kind = AssessmentKind.CONTENT), "s1", names)
        assertEquals(SkillCategory.INTERVIEW_CONTENT, repo.skills.value.getValue("depth").category)
    }

    @Test
    fun aSkillBecomesEstablishedAfterThreeObservationsFromTwoSessions() = runTest {
        intake.record(assessment("a1", mapOf("clarity" to 4)), "s1", names)
        intake.record(assessment("a2", mapOf("clarity" to 4)), "s1", names)
        assertTrue(repo.skills.value.getValue("clarity").isProvisional)

        intake.record(assessment("a3", mapOf("clarity" to 4)), "s2", names)

        val clarity = repo.skills.value.getValue("clarity")
        assertFalse(clarity.isProvisional)
        assertEquals(4.0, clarity.level!!, 0.001)
        assertEquals(2, clarity.sessionCount)
    }

    @Test
    fun anEstablishedWeakSkillGetsOneReviewCard() = runTest {
        intake.record(assessment("a1", mapOf("depth" to 2)), "s1", names)
        intake.record(assessment("a2", mapOf("depth" to 2)), "s2", names)
        assertTrue("no card while provisional", repo.cards.value.isEmpty())

        val summary = intake.record(assessment("a3", mapOf("depth" to 2)), "s3", names)

        assertEquals(1, summary.reviewCardsCreated)
        val card = repo.cards.value.values.single()
        assertEquals("depth", card.skillId)
        assertEquals(now + day, card.nextReviewDue)
    }

    @Test
    fun aDueCardIsReviewedPromotedOnAPassAndResetOnAFail() = runTest {
        repeat(3) { intake.record(assessment("a$it", mapOf("depth" to 2)), "s$it", names) }
        val created = repo.cards.value.values.single()

        now += 2 * day
        intake.record(assessment("pass", mapOf("depth" to 4)), "s-pass", names)
        val promoted = repo.cards.value.getValue(created.id)
        assertEquals(2, promoted.box)
        assertEquals(now + 3 * day, promoted.nextReviewDue)

        now += 4 * day
        intake.record(assessment("fail", mapOf("depth" to 1)), "s-fail", names)
        assertEquals(1, repo.cards.value.getValue(created.id).box)
    }

    @Test
    fun aCardThatIsNotYetDueIsLeftAlone() = runTest {
        repeat(3) { intake.record(assessment("a$it", mapOf("depth" to 2)), "s$it", names) }
        val before = repo.cards.value.values.single()

        intake.record(assessment("early", mapOf("depth" to 5)), "s-early", names)

        assertEquals(before, repo.cards.value.values.single())
    }

    @Test
    fun lowScoresInThreeSessionsCreateOneRecurringMistakeWithEvidence() = runTest {
        intake.record(assessment("a1", mapOf("clarity" to 2)), "s1", names)
        intake.record(assessment("a2", mapOf("clarity" to 1)), "s2", names)
        assertTrue(repo.memoryItems.value.isEmpty())

        val summary = intake.record(assessment("a3", mapOf("clarity" to 2)), "s3", names)
        intake.record(assessment("a4", mapOf("clarity" to 2)), "s4", names)

        assertEquals(1, summary.recurringMistakesCreated)
        val item = repo.memoryItems.value.values.single()
        assertEquals(MemoryItemType.RECURRING_MISTAKE, item.type)
        assertEquals("clarity", item.skillId)
        assertEquals(3, repo.evidence.size)
        assertEquals(setOf("s1", "s2", "s3"), repo.evidence.map { it.sessionId }.toSet())
    }

    @Test
    fun aRejectedRecurringMistakeIsNotRecreated() = runTest {
        repeat(3) { intake.record(assessment("a$it", mapOf("clarity" to 1)), "s$it", names) }
        val item = repo.memoryItems.value.values.single()
        repo.updateMemoryItemStatus(item.id, MemoryItemStatus.REJECTED)

        intake.record(assessment("a9", mapOf("clarity" to 1)), "s9", names)

        assertEquals(1, repo.memoryItems.value.size)
        assertEquals(MemoryItemStatus.REJECTED, repo.memoryItems.value.values.single().status)
    }

    @Test
    fun anAssessmentWithNoScoredDimensionsChangesNothing() = runTest {
        val summary = intake.record(assessment("a1", emptyMap()), "s1", names)
        assertEquals(0, summary.observationsRecorded)
        assertTrue(repo.skills.value.isEmpty())
    }
}
