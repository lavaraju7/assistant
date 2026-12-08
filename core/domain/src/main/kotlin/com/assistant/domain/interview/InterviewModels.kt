package com.assistant.domain.interview

import kotlinx.serialization.Serializable

/**
 * Interview category (F7.1, F7.2, F7.3; ARCHITECTURE.md amendment A8).
 *
 * Technical, behavioural and scenario interviews share one state machine and screen;
 * this is the only thing that distinguishes them at runtime.
 */
enum class InterviewMode {
    TECHNICAL,
    BEHAVIOURAL,
    SCENARIO
}

/**
 * Behavioural answer framework (F7.2). Adds one rubric dimension per framework element
 * when scoring a behavioural answer (ARCHITECTURE.md section 9); the dimension keys this
 * maps to are chosen by the active coaching pack's rubric, not hardcoded here.
 */
enum class BehaviouralFramework {
    STAR,
    CAR,
    SOAR
}

/**
 * Adaptive difficulty level (F7.7). Moves one step per two consecutive content bands
 * at or above 4 (up) or at or below 2 (down); see [InterviewEngine.recordContentBand].
 */
enum class InterviewDifficulty {
    EASY,
    MEDIUM,
    HARD
}

/** What the `Decide` call chose, after code-enforced limits are applied (ARCHITECTURE.md section 9). */
enum class DecideAction {
    FOLLOW_UP,
    CHALLENGE,
    NEXT
}

/** Current point in the Configure -> Ask -> AwaitAnswer -> Decide -> ... -> Report state machine. */
enum class InterviewPhase {
    AWAITING_ANSWER,
    COMPLETED
}

/**
 * Per-question record: the original question plus every follow-up/challenge answer given to it,
 * and the (later, Task 4) evaluation results. One record exists per original question asked,
 * not per answer - a follow-up extends the same record rather than starting a new one.
 */
@Serializable
data class InterviewQuestionRecord(
    val index: Int,
    /** The question as currently displayed - replaced with the latest follow-up/challenge text. */
    val questionText: String,
    /** The original question that opened this record; never overwritten, used for evaluation (F7.9). */
    val originalQuestionText: String = questionText,
    val questionTurnId: String,
    val followUpCount: Int = 0,
    val challengeUsed: Boolean = false,
    val answerTurnIds: List<String> = emptyList(),
    val answerTexts: List<String> = emptyList(),
    val contentAssessmentId: String? = null,
    val communicationAssessmentId: String? = null,
    /** Difficulty when this question was asked; null for interviews before P2.4 (AL4). */
    val difficulty: InterviewDifficulty? = null
)

/**
 * The interview state machine's full state, persisted as [com.assistant.domain.session.Session.stateJson]
 * after every transition (ARCHITECTURE.md section 9, N3) so a killed interview resumes at the same question.
 */
@Serializable
data class InterviewState(
    val mode: InterviewMode,
    val topic: String,
    val packId: String,
    val packVersion: String,
    val challengeModeEnabled: Boolean = false,
    val useLibrary: Boolean = false,
    val framework: BehaviouralFramework? = null,
    val targetQuestionCount: Int = 5,
    val difficulty: InterviewDifficulty = InterviewDifficulty.MEDIUM,
    val askedQuestionSummaries: List<String> = emptyList(),
    val questions: List<InterviewQuestionRecord> = emptyList(),
    val phase: InterviewPhase = InterviewPhase.AWAITING_ANSWER,
    val consecutiveHighBands: Int = 0,
    val consecutiveLowBands: Int = 0
) {
    /** Follow-up and challenge limits are enforced in code, never left to the model (ARCHITECTURE.md section 9). */
    companion object {
        const val MAX_FOLLOW_UPS_PER_QUESTION = 2
    }

    val currentQuestion: InterviewQuestionRecord?
        get() = questions.lastOrNull()
}
