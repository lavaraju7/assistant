package com.assistant.domain.interview

import com.assistant.domain.interview.InterviewerStyle

/**
 * Text blocks for each interviewer style (P2.5 Task 2, decision 63), placed inside
 * `<coaching_policy>` of question and hint prompts only. They describe tone and focus; the
 * limits on follow-ups, challenges and hints are enforced in code (SPEC IS2). Never used by
 * evaluation prompts (IS1). Changing any text bumps [VERSION].
 */
object InterviewStylePrompts {
    const val VERSION = "1.0.0"

    fun policyFor(style: InterviewerStyle): String = when (style) {
        InterviewerStyle.STRICT_INTERVIEWER ->
            "Interviewer style: strict interviewer. Be formal and concise. Do not praise or reassure. " +
                "Ask precise questions and expect precise answers."
        InterviewerStyle.PATIENT_MENTOR ->
            "Interviewer style: patient mentor. Be warm and encouraging. Phrase questions so they invite the " +
                "candidate to think aloud, and build on what they got right."
        InterviewerStyle.TECHNICAL_REVIEWER ->
            "Interviewer style: technical reviewer. Focus on correctness, edge cases, trade-offs and the reasons " +
                "behind each choice, as in a design or code review."
        InterviewerStyle.COMMUNICATION_COACH ->
            "Interviewer style: direct communication coach. Ask questions that need a clear, structured answer, " +
                "and keep each question short and plain."
        InterviewerStyle.PRESENTATION_COACH ->
            "Interviewer style: presentation coach. Ask questions that need the candidate to explain an idea to " +
                "an audience: the main point first, then support for it."
    }
}
