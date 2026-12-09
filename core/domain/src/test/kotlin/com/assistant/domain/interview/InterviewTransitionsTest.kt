package com.assistant.domain.interview

import com.assistant.domain.interview.InterviewTransitions.AfterQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PRAGMA_FINDINGS S2: the interview's transition rules, tested without any I/O. */
class InterviewTransitionsTest {

    private fun question(index: Int, stage: Int = 0) =
        InterviewQuestionRecord(index = index, questionText = "Q$index", questionTurnId = "t$index", stageIndex = stage)

    private fun single(asked: Int, target: Int = 3) = InterviewState(
        mode = InterviewMode.TECHNICAL, topic = "Databases", packId = "p", packVersion = "1",
        targetQuestionCount = target, questions = List(asked) { question(it) }
    )

    private fun stage(kind: StageKind = StageKind.STANDARD, count: Int = 2) =
        InterviewStage(title = "s", kind = kind, mode = InterviewMode.TECHNICAL, topic = "t", packId = "p", questionCount = count)

    private fun loop(stageIndex: Int, askedInStage: Int) = InterviewState(
        mode = InterviewMode.TECHNICAL, topic = "t", packId = "p", packVersion = "1",
        stages = listOf(stage(), stage(StageKind.DEEP_DIVE)), stageIndex = stageIndex,
        questions = List(askedInStage) { question(it, stageIndex) }
    )

    @Test
    fun theModelsActionStandsWithinTheLimits() {
        assertEquals(DecideAction.FOLLOW_UP, InterviewTransitions.effectiveAction(DecideAction.FOLLOW_UP, 1, false))
        assertEquals(DecideAction.CHALLENGE, InterviewTransitions.effectiveAction(DecideAction.CHALLENGE, 0, true))
        assertEquals(DecideAction.NEXT, InterviewTransitions.effectiveAction(DecideAction.NEXT, 2, true))
    }

    @Test
    fun aFollowUpPastTheBudgetMovesOn() {
        assertEquals(DecideAction.NEXT, InterviewTransitions.effectiveAction(DecideAction.FOLLOW_UP, 0, true))
    }

    @Test
    fun aDisallowedChallengeBecomesAFollowUpOnlyWhileBudgetRemains() {
        assertEquals(DecideAction.FOLLOW_UP, InterviewTransitions.effectiveAction(DecideAction.CHALLENGE, 1, false))
        assertEquals(DecideAction.NEXT, InterviewTransitions.effectiveAction(DecideAction.CHALLENGE, 0, false))
    }

    @Test
    fun aSingleInterviewAsksUntilItsTargetThenCompletes() {
        assertEquals(AfterQuestion.NextQuestion, InterviewTransitions.afterQuestion(single(asked = 2)))
        assertEquals(AfterQuestion.Complete, InterviewTransitions.afterQuestion(single(asked = 3)))
        assertNull("a single interview has no stages to end", InterviewTransitions.endedStageIndex(single(asked = 3)))
    }

    @Test
    fun aLoopMovesToTheNextStageThenCompletesAfterTheLast() {
        assertEquals(AfterQuestion.NextQuestion, InterviewTransitions.afterQuestion(loop(0, askedInStage = 1)))
        assertNull(InterviewTransitions.endedStageIndex(loop(0, askedInStage = 1)))
        assertEquals(AfterQuestion.NextStage(1), InterviewTransitions.afterQuestion(loop(0, askedInStage = 2)))
        assertEquals(0, InterviewTransitions.endedStageIndex(loop(0, askedInStage = 2)))
        assertEquals(AfterQuestion.Complete, InterviewTransitions.afterQuestion(loop(1, askedInStage = 2)))
        assertEquals(1, InterviewTransitions.endedStageIndex(loop(1, askedInStage = 2)))
    }

    @Test
    fun onlyADeepDiveStageOpensWithTheContextProbe() {
        assertNull(InterviewTransitions.openingProbe(loop(0, 0)))
        assertEquals(DeepDiveProbe.CONTEXT, InterviewTransitions.openingProbe(loop(0, 0).atStage(1)))
    }

    @Test
    fun answersAndProbesUpdateOnlyTheCurrentQuestion() {
        val state = single(asked = 2)
        val answered = InterviewTransitions.withAnswer(state.currentQuestion!!, "a1", "An answer", recordingId = null)
        assertEquals(listOf("a1"), answered.answerTurnIds)
        assertEquals(listOf("An answer"), answered.answerTexts)
        assertTrue(answered.answerRecordingIds.isEmpty())

        val followedUp = InterviewTransitions.withProbe(answered, DecideAction.FOLLOW_UP, "t9", "Why?")
        assertEquals(1, followedUp.followUpCount)
        assertFalse(followedUp.challengeUsed)
        assertEquals("Why?", followedUp.questionText)
        assertEquals("the original question is kept for evaluation", "Q1", followedUp.originalQuestionText)

        val challenged = InterviewTransitions.withProbe(answered, DecideAction.CHALLENGE, "t9", "Are you sure?")
        assertTrue(challenged.challengeUsed)
        assertEquals(0, challenged.followUpCount)

        val updated = InterviewTransitions.withCurrentQuestion(state, followedUp)
        assertEquals(state.questions.first(), updated.questions.first())
        assertEquals(followedUp, updated.currentQuestion)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nextIsNotAProbe() {
        InterviewTransitions.withProbe(question(0), DecideAction.NEXT, "t", "x")
    }

    @Test
    fun theSummaryIsTheFirstLineCappedAt140Characters() {
        assertEquals("First line", InterviewTransitions.summary("First line\nSecond line"))
        assertEquals(140, InterviewTransitions.summary("x".repeat(300)).length)
    }
}
