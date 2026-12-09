package com.assistant.domain.evaluation

import com.assistant.domain.prompt.PromptConstants
import com.assistant.domain.evaluation.PackExercise
import com.assistant.domain.evaluation.Rubric
import com.assistant.domain.evaluation.RubricDimension
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** PRAGMA_FINDINGS G2: what the evaluation prompts contain, and how a retry is bounded. */
class EvaluationPromptBuilderTest {

    private val rubric = Rubric(
        id = "clarity-rubric",
        version = "2.1.0",
        dimensions = listOf(
            RubricDimension("clarity", "Clarity", listOf("Unclear", "Patchy", "Mostly clear", "Clear", "Crisp")),
            RubricDimension("structure", "Structure", listOf("None", "Weak", "Some", "Good", "Strong"))
        )
    )
    private val exercises = listOf(
        PackExercise("ex-1", "One-sentence summary", "Summarise in one sentence.", 60, listOf("clarity", "conciseness"))
    )

    private val List<ChatMessage>.user get() = single { it.role == ChatRole.USER }.content

    private fun communication(
        answer: String = "  So the main point is caching.  ",
        prompt: String? = null,
        facts: SpeechFactsContext? = null
    ) = EvaluationPromptBuilder.buildCommunicationEvaluationPrompt(answer, prompt, rubric, exercises, facts)

    @Test
    fun communicationPromptUsesTheVersionedSystemPrompt() {
        val messages = communication()
        assertEquals(listOf(ChatRole.SYSTEM, ChatRole.USER), messages.map { it.role })
        assertEquals(PromptConstants.COMMUNICATION_EVALUATION_SYSTEM_PROMPT, messages[0].content)
    }

    @Test
    fun communicationPromptLimitsEvidenceLengthSoTheReplyFitsItsTokenBudget() {
        // Found on a tablet 2026-12-09: whole-answer quotes under most dimensions pushed the reply
        // past the token cap and the cut-off JSON failed validation.
        assertEquals("1.3.0", PromptConstants.PROMPT_VERSION_COMMUNICATION_EVAL)
        val messages = communication()
        assertTrue(messages[0].content.contains("at most 15 words"))
        assertTrue(messages[0].content.contains("at most two quotes per dimension"))
        assertTrue(messages.user.contains("at most 15 words"))
    }

    @Test
    fun communicationPromptStillRequiresProblemsForLowScoringDimensions() {
        // With the brevity rule alone the model left 'problems' empty for a rambling answer (2026-12-09).
        val messages = communication()
        assertTrue(messages[0].content.contains("at least one entry"))
        assertTrue(messages.user.contains("list at least one problem"))
    }

    @Test
    fun rubricDimensionsAndNumberedBandsAreAllListed() {
        val user = communication().user
        assertTrue(user.contains("<rubric id=\"clarity-rubric\" version=\"2.1.0\">"))
        assertTrue(user.contains("- key: clarity (Clarity)\n  Band 1: Unclear\n"))
        assertTrue(user.contains("  Band 5: Crisp\n"))
        assertTrue(user.contains("- key: structure (Structure)\n"))
        assertTrue(user.contains("- id: \"ex-1\" | title: One-sentence summary | targetSkills: clarity, conciseness"))
    }

    @Test
    fun transcriptIsTrimmedAndTagged() {
        assertTrue(communication().user.contains("<speaker_transcript>\nSo the main point is caching.\n</speaker_transcript>"))
    }

    @Test
    fun exercisePromptAppearsOnlyWhenGiven() {
        assertFalse(communication(prompt = "  ").user.contains("<exercise_prompt>"))
        assertTrue(communication(prompt = " Explain caching. ").user.contains("<exercise_prompt>\nExplain caching.\n</exercise_prompt>"))
    }

    @Test
    fun speechFactsAreOptionalAndLabelledAsMeasurements() {
        assertFalse(communication().user.contains("<speech_facts>"))
        val user = communication(facts = SpeechFactsContext(wpm = 142.46, pauseCount = 3, fillerCount = 5)).user
        assertTrue(user.contains("(Deterministic audio measurements provided for read-only reference)"))
        assertTrue(user.contains("- Pace: 142.5 words per minute"))
        assertTrue(user.contains("- Pauses detected: 3"))
        assertTrue(user.contains("- Filler words: 5"))
    }

    @Test
    fun paceIsWrittenTheSameWayInEveryDeviceLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY) // decimal comma
            val user = communication(facts = SpeechFactsContext(wpm = 142.46, pauseCount = 0, fillerCount = 0)).user
            assertTrue(user, user.contains("- Pace: 142.5 words per minute"))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun contentEvaluationSeesOnlyQuestionAndAnswerNeverDelivery() {
        val messages = EvaluationPromptBuilder.buildContentEvaluationPrompt(" What is LRU? ", " Evicts the oldest-used entry. ", rubric, exercises)
        assertEquals(PromptConstants.INTERVIEW_CONTENT_EVALUATION_SYSTEM_PROMPT, messages[0].content)
        val user = messages.user
        assertTrue(user.contains("<question>\nWhat is LRU?\n</question>"))
        assertTrue(user.contains("<answer>\nEvicts the oldest-used entry.\n</answer>"))
        assertTrue(user.contains("<calibration_examples>"))
        assertTrue(user.contains("<rubric id=\"clarity-rubric\" version=\"2.1.0\">"))
        assertFalse(user.contains("<speech_facts>"))
        assertFalse(user.contains("words per minute"))
    }

    @Test
    fun retryAppendsThePreviousOutputAndTheErrorsWithoutChangingTheOriginal() {
        val original = communication()
        val retry = EvaluationPromptBuilder.buildRetryPrompt(original, previousOutput = "{\"bad\":1}", validationErrors = "band out of range")

        assertEquals(2, original.size)
        assertEquals(original, retry.take(2))
        assertEquals(ChatMessage(ChatRole.ASSISTANT, "{\"bad\":1}"), retry[2])
        assertEquals(ChatRole.USER, retry[3].role)
        assertTrue(retry[3].content.startsWith("Your previous evaluation output failed strict validation:\nband out of range\n\n"))
        assertEquals(4, retry.size)
    }

    @Test
    fun retryCapsLongOutputAndErrorsSoTheContextDoesNotOverflow() {
        val retry = EvaluationPromptBuilder.buildRetryPrompt(communication(), "x".repeat(5000), "e".repeat(3000))

        assertEquals("x".repeat(1200) + "... [truncated]", retry[2].content)
        val feedback = retry[3].content
        assertTrue(feedback.contains("e".repeat(800) + "... [and more validation errors, truncated]"))
        assertFalse(feedback.contains("e".repeat(801)))
    }

    @Test
    fun retryKeepsOutputAndErrorsExactlyAtTheLimit() {
        val retry = EvaluationPromptBuilder.buildRetryPrompt(communication(), "x".repeat(1200), "e".repeat(800))
        assertEquals("x".repeat(1200), retry[2].content)
        assertFalse(retry[3].content.contains("truncated"))
    }
}
