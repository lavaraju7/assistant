package com.assistant.domain.session

import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.ProblemItem
import com.assistant.domain.evaluation.StrengthItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatSummaryTest {
    private fun turn(id: String, role: TurnRole, text: String) =
        Turn(id = id, sessionId = "s", turnIndex = 0, role = role, text = text, createdAt = 0)

    private fun rating(turnId: String, at: Long, focus: String, exerciseId: String? = null) = AssessmentRecord(
        id = "$turnId-$at",
        turnId = turnId,
        kind = AssessmentKind.entries.first(),
        rubricId = "r",
        rubricVersion = "1",
        packId = "p",
        packVersion = "1",
        promptVersion = "1",
        modelId = "m",
        samplingParameters = "",
        evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(
            dimensions = emptyList(),
            strengths = listOf(StrengthItem(point = "Clear opening", evidence = "")),
            problems = listOf(ProblemItem(point = focus, evidence = "", impact = "", suggestion = "Try again")),
            exerciseId = exerciseId
        ),
        createdAtMs = at
    )

    private val turns = listOf(
        turn("a", TurnRole.USER, "one two  three"),
        turn("b", TurnRole.ASSISTANT, "not counted at all"),
        turn("c", TurnRole.USER, "four five")
    )

    @Test
    fun onlyTheUsersMessagesAreCounted() {
        val summary = ChatSummaries.of(turns, emptyList())

        assertEquals(2, summary.messages)
        assertEquals(5, summary.words)
        assertEquals(0, summary.ratedMessages)
        assertNull(summary.exerciseId)
    }

    @Test
    fun theNewestRatingOfAMessageWinsAndRepeatedPointsAppearOnce() {
        val summary = ChatSummaries.of(
            turns,
            listOf(
                rating("a", 1, "Old point", "old"),
                rating("a", 2, "Lead with the point", "explain_60s"),
                rating("c", 3, "Lead with the point"),
                rating("elsewhere", 4, "Not from this chat")
            )
        )

        assertEquals(2, summary.ratedMessages)
        assertEquals(listOf("Lead with the point"), summary.focus.map { it.point })
        assertEquals(listOf("Clear opening"), summary.strengths)
        assertEquals("explain_60s", summary.exerciseId)
    }
}
