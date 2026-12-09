package com.assistant.domain.interview

/**
 * The interview's state transitions as pure functions (PRAGMA_FINDINGS S2, ARCHITECTURE.md
 * section 9). [InterviewEngine] does the I/O around them: model calls through
 * [InterviewQuestionGenerator], saving turns and state through the session repository.
 *
 * The limits here are enforced in code whatever the model's Decide call asks for (Hard Rule 4).
 */
object InterviewTransitions {

    /** Where the interview goes once the current question is closed. */
    sealed interface AfterQuestion {
        /** The last question of the last stage was answered. */
        data object Complete : AfterQuestion
        /** Another question in the same stage. */
        data object NextQuestion : AfterQuestion
        /** The stage is done; the next question opens stage [index]. */
        data class NextStage(val index: Int) : AfterQuestion
    }

    /**
     * The action actually taken for a [requested] Decide action: a follow-up past the budget
     * becomes NEXT; a disallowed challenge becomes a follow-up while budget remains, else NEXT.
     */
    fun effectiveAction(requested: DecideAction, followUpBudgetRemaining: Int, challengeAllowed: Boolean): DecideAction =
        when {
            requested == DecideAction.FOLLOW_UP && followUpBudgetRemaining <= 0 -> DecideAction.NEXT
            requested == DecideAction.CHALLENGE && !challengeAllowed ->
                if (followUpBudgetRemaining > 0) DecideAction.FOLLOW_UP else DecideAction.NEXT
            else -> requested
        }

    /** The step after closing the current question of [state]. */
    fun afterQuestion(state: InterviewState): AfterQuestion {
        val stageDone = state.questionsInCurrentStage >= state.currentStage.questionCount
        return when {
            !stageDone -> AfterQuestion.NextQuestion
            state.stageIndex >= state.effectiveStages.lastIndex -> AfterQuestion.Complete
            else -> AfterQuestion.NextStage(state.stageIndex + 1)
        }
    }

    /** The loop stage that closing the current question finishes, or null (decision 68). */
    fun endedStageIndex(state: InterviewState): Int? =
        state.stageIndex.takeIf { state.isLoop && afterQuestion(state) != AfterQuestion.NextQuestion }

    /** The probe a new question opens with: [DeepDiveProbe.CONTEXT] for a deep-dive stage. */
    fun openingProbe(state: InterviewState): DeepDiveProbe? =
        if (state.currentStage.kind == StageKind.DEEP_DIVE) DeepDiveProbe.CONTEXT else null

    /** [state] with its current (last) question replaced by [record]. */
    fun withCurrentQuestion(state: InterviewState, record: InterviewQuestionRecord): InterviewState =
        state.copy(questions = state.questions.dropLast(1) + record)

    /** [record] with one more answer given to it. */
    fun withAnswer(record: InterviewQuestionRecord, turnId: String, text: String, recordingId: String?): InterviewQuestionRecord =
        record.copy(
            answerTurnIds = record.answerTurnIds + turnId,
            answerTexts = record.answerTexts + text,
            answerRecordingIds = record.answerRecordingIds + listOfNotNull(recordingId)
        )

    /** [record] after the interviewer asked [text] about the same question, for [action]. */
    fun withProbe(record: InterviewQuestionRecord, action: DecideAction, turnId: String, text: String): InterviewQuestionRecord {
        require(action != DecideAction.NEXT) { "NEXT opens a new question, not a probe of this one" }
        val asked = record.copy(questionTurnId = turnId, questionText = text)
        return if (action == DecideAction.CHALLENGE) asked.copy(challengeUsed = true)
        else asked.copy(followUpCount = record.followUpCount + 1)
    }

    /** The short line kept for a closed question so later questions are not repeats. */
    fun summary(questionText: String): String =
        questionText.lineSequence().firstOrNull()?.take(SUMMARY_LENGTH) ?: questionText.take(SUMMARY_LENGTH)

    private const val SUMMARY_LENGTH = 140
}
