package com.assistant.domain.interview

import kotlinx.serialization.Serializable

/**
 * Interviewer styles (G7, P2.5 Task 2, decision 63). A style changes how questions are asked
 * (its text block in `<coaching_policy>`, `domain.prompt.InterviewStylePrompts`) and which
 * follow-up actions are allowed; the limits below are enforced by [InterviewEngine], whatever
 * the model's `Decide` call returns (SPEC IS2). Styles never reach evaluation (IS1).
 *
 * @property followUpBudget follow-ups allowed per question.
 * @property allowsChallenges whether challenge questions may be used (still needs challenge mode on).
 * @property allowsHint whether the user may ask for one hint per question.
 */
@Serializable
enum class InterviewerStyle(
    val followUpBudget: Int,
    val allowsChallenges: Boolean,
    val allowsHint: Boolean
) {
    STRICT_INTERVIEWER(followUpBudget = 2, allowsChallenges = true, allowsHint = false),
    PATIENT_MENTOR(followUpBudget = 2, allowsChallenges = false, allowsHint = true),
    TECHNICAL_REVIEWER(followUpBudget = 2, allowsChallenges = true, allowsHint = false),
    COMMUNICATION_COACH(followUpBudget = 1, allowsChallenges = false, allowsHint = true),
    PRESENTATION_COACH(followUpBudget = 1, allowsChallenges = false, allowsHint = false);

    companion object {
        /** Limits for interviews with no style (saved before P2.5, or none chosen): Phase 1 behaviour. */
        const val DEFAULT_FOLLOW_UP_BUDGET = InterviewState.MAX_FOLLOW_UPS_PER_QUESTION
    }
}

/** Follow-ups still allowed for [record] under [style] (null = Phase 1 limits). */
fun followUpBudgetRemaining(style: InterviewerStyle?, record: InterviewQuestionRecord): Int =
    (style?.followUpBudget ?: InterviewerStyle.DEFAULT_FOLLOW_UP_BUDGET) - record.followUpCount

/** Whether a challenge may be asked now: challenge mode on, the style allows it, and none used yet. */
fun challengeAllowed(style: InterviewerStyle?, challengeModeEnabled: Boolean, record: InterviewQuestionRecord): Boolean =
    challengeModeEnabled && (style?.allowsChallenges ?: true) && !record.challengeUsed

/** Whether the user may ask for a hint on [record] now: one per question, only for styles that allow it. */
fun hintAllowed(style: InterviewerStyle?, record: InterviewQuestionRecord): Boolean =
    style?.allowsHint == true && record.hintText == null
