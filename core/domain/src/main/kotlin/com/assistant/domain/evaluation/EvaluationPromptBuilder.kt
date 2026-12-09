package com.assistant.domain.evaluation

import com.assistant.domain.prompt.PromptConstants
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.domain.evaluation.PackExercise
import com.assistant.domain.evaluation.Rubric
import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.ChatRole
import java.util.Locale

data class SpeechFactsContext(
    val wpm: Double,
    val pauseCount: Int,
    val fillerCount: Int
) {
    companion object {
        /** The measured facts Call B may see from a recording's report (S3). */
        fun from(report: SpeechReport) = SpeechFactsContext(
            wpm = report.pace.value.overallWpm,
            pauseCount = report.pauses.value.count,
            fillerCount = report.fluency.value.fillersCount
        )
    }
}

object EvaluationPromptBuilder {

    fun buildCommunicationEvaluationPrompt(
        userAnswer: String,
        questionOrPrompt: String? = null,
        rubric: Rubric,
        exercises: List<PackExercise>,
        speechFacts: SpeechFactsContext? = null
    ): List<ChatMessage> {
        val userPromptBuilder = StringBuilder()

        userPromptBuilder.append("<rubric id=\"${rubric.id}\" version=\"${rubric.version}\">\n")
        userPromptBuilder.append("Dimensions to assess:\n")
        rubric.dimensions.forEach { dim ->
            userPromptBuilder.append("- key: ${dim.key} (${dim.name})\n")
            dim.bandDescriptors.forEachIndexed { i, desc ->
                userPromptBuilder.append("  Band ${i + 1}: $desc\n")
            }
        }
        userPromptBuilder.append("</rubric>\n\n")

        userPromptBuilder.append("<available_exercises>\n")
        exercises.forEach { ex ->
            userPromptBuilder.append("- id: \"${ex.id}\" | title: ${ex.title} | targetSkills: ${ex.targetSkills.joinToString(", ")}\n")
        }
        userPromptBuilder.append("</available_exercises>\n\n")

        if (speechFacts != null) {
            userPromptBuilder.append("<speech_facts>\n")
            userPromptBuilder.append("(Deterministic audio measurements provided for read-only reference)\n")
            // Locale.ROOT: on a decimal-comma phone the model was told "142,5 words per minute".
            userPromptBuilder.append(String.format(Locale.ROOT, "- Pace: %.1f words per minute\n", speechFacts.wpm))
            userPromptBuilder.append("- Pauses detected: ${speechFacts.pauseCount}\n")
            userPromptBuilder.append("- Filler words: ${speechFacts.fillerCount}\n")
            userPromptBuilder.append("</speech_facts>\n\n")
        }

        if (!questionOrPrompt.isNullOrBlank()) {
            userPromptBuilder.append("<exercise_prompt>\n")
            userPromptBuilder.append(questionOrPrompt.trim())
            userPromptBuilder.append("\n</exercise_prompt>\n\n")
        }

        userPromptBuilder.append("<speaker_transcript>\n")
        userPromptBuilder.append(userAnswer.trim())
        userPromptBuilder.append("\n</speaker_transcript>\n\n")

        userPromptBuilder.append(
            "Evaluate the speaker transcript using the rubric and output the result strictly according to the JSON schema. " +
                "CRITICAL: Every dimension key listed in the rubric above must appear exactly once in your output, " +
                "either scored in 'dimensions' with a band 1-5, or listed by key in 'not_assessable' if the transcript " +
                "gives no basis to judge it. Do not silently omit a dimension. " +
                "CRITICAL: Every quote you place in an 'evidence' field must be copied character-for-character from the " +
                "<speaker_transcript> above. Never paraphrase, summarize, or invent a quote. If no exact wording in the " +
                "transcript supports a point you want to make, do not make that point - use 'not_assessable' instead. " +
                "CRITICAL: 'improved_example.original' must be ONE short sentence or clause copied verbatim from the " +
                "transcript - the single weakest moment, never the whole transcript and never most of it. If the " +
                "transcript has many words, picking one short sentence out of it, not rewriting it end to end, is what " +
                "is required. " +
                "CRITICAL: Keep the whole reply short or it is cut off and discarded: each 'evidence' quote at most 15 words, " +
                "at most two quotes per dimension, never the same quote under several dimensions, one-sentence rationales. " +
                "CRITICAL: Short does not mean skipping problems: if any dimension scores 3 or below, list at least one problem for it with a short verbatim quote."
        )

        return listOf(
            ChatMessage(ChatRole.SYSTEM, PromptConstants.COMMUNICATION_EVALUATION_SYSTEM_PROMPT),
            ChatMessage(ChatRole.USER, userPromptBuilder.toString())
        )
    }

    /**
     * Builds the prompt for interview Call A (content evaluation), given only the question and
     * answer text - never the speaker's delivery (ARCHITECTURE.md section 7, P4, F7.9).
     */
    fun buildContentEvaluationPrompt(
        question: String,
        answer: String,
        rubric: Rubric,
        exercises: List<PackExercise>
    ): List<ChatMessage> {
        val userPromptBuilder = StringBuilder()

        userPromptBuilder.append("<rubric id=\"${rubric.id}\" version=\"${rubric.version}\">\n")
        userPromptBuilder.append("Dimensions to assess:\n")
        rubric.dimensions.forEach { dim ->
            userPromptBuilder.append("- key: ${dim.key} (${dim.name})\n")
            dim.bandDescriptors.forEachIndexed { i, desc ->
                userPromptBuilder.append("  Band ${i + 1}: $desc\n")
            }
        }
        userPromptBuilder.append("</rubric>\n\n")

        userPromptBuilder.append("<available_exercises>\n")
        exercises.forEach { ex ->
            userPromptBuilder.append("- id: \"${ex.id}\" | title: ${ex.title} | targetSkills: ${ex.targetSkills.joinToString(", ")}\n")
        }
        userPromptBuilder.append("</available_exercises>\n\n")

        userPromptBuilder.append("<calibration_examples>\n")
        userPromptBuilder.append("Example 1 (Fluent but factually WRONG -> Band 1):\n")
        userPromptBuilder.append("Question: \"What is the worst-case time complexity of quicksort?\"\n")
        userPromptBuilder.append("Answer: \"Quicksort is remarkably engineered to partition inputs uniformly, guaranteeing an optimal O(n) linear worst-case runtime across all scenarios.\"\n")
        userPromptBuilder.append("Output snippet for technical_correctness: {\"key\": \"technical_correctness\", \"evidence\": [\"guaranteeing an optimal O(n) linear worst-case runtime\"], \"rationale\": \"Factually false: quicksort's worst-case complexity is O(n^2) when pivots are unbalanced, never O(n). Fluent wording does not make a wrong claim accurate.\", \"band\": 1}\n\n")
        userPromptBuilder.append("Example 2 (Clumsy/hesitant but factually CORRECT -> Band 5):\n")
        userPromptBuilder.append("Question: \"What is the difference between a stack and a queue?\"\n")
        userPromptBuilder.append("Answer: \"Um, stack is like, last in first out, LIFO. You push and pop from top. Queue is, uh, first in first out, FIFO, like a line.\"\n")
        userPromptBuilder.append("Output snippet for technical_correctness: {\"key\": \"technical_correctness\", \"evidence\": [\"last in first out, LIFO\", \"first in first out, FIFO\"], \"rationale\": \"Completely accurate: correctly identifies LIFO ordering with push/pop for a stack and FIFO ordering for a queue. Fillers and fragments do not reduce technical accuracy.\", \"band\": 5}\n")
        userPromptBuilder.append("</calibration_examples>\n\n")

        userPromptBuilder.append("<question>\n${question.trim()}\n</question>\n\n")
        userPromptBuilder.append("<answer>\n${answer.trim()}\n</answer>\n\n")

        userPromptBuilder.append("Evaluate the answer's content against the rubric and output the result strictly according to the JSON schema. " +
            "For each dimension, extract exact verbatim 'evidence' and state your 'rationale' verifying technical accuracy BEFORE choosing the 'band' integer. " +
            "CRITICAL: Judge only correctness, understanding, depth, approach, trade-offs and completeness - never delivery or communication style. " +
            "CRITICAL: Ignore how fluent, confident, or well-phrased the answer sounds - that is NOT evidence of correctness. " +
            "A smoothly worded, confident-sounding answer that states a wrong fact (e.g. a wrong Big-O complexity, a wrong definition) " +
            "must still score Band 1 or 2 on technical_correctness. Conversely, ignore filler words, false starts, or fragmented sentences - " +
            "that is NOT evidence of incorrectness. A hesitant, broken-up, or repetitive answer that states the technically correct " +
            "fact must still score Band 4 or 5 on technical_correctness. " +
            "Every dimension key listed in the rubric above must appear exactly once, either scored in 'dimensions' or listed in 'not_assessable'. " +
            "CRITICAL: Every quote you place in an 'evidence' field must be copied character-for-character from the <answer> above. " +
            "Never paraphrase, summarize, or invent a quote. If no exact wording in the answer supports a point you want to make, " +
            "do not make that point - use 'not_assessable' instead. " +
            "CRITICAL: 'improved_example.original' must be ONE short sentence or clause copied verbatim from the answer - the " +
            "single weakest moment, never the whole answer and never most of it. If the answer has many words, picking one " +
            "short sentence out of it, not rewriting it end to end, is what is required.")

        return listOf(
            ChatMessage(ChatRole.SYSTEM, com.assistant.domain.prompt.PromptConstants.INTERVIEW_CONTENT_EVALUATION_SYSTEM_PROMPT),
            ChatMessage(ChatRole.USER, userPromptBuilder.toString())
        )
    }

    /**
     * [previousOutput] and [validationErrors] are capped before being embedded: a model that
     * fails validation on many fields at once (e.g. fabricating evidence for every dimension)
     * produces an error list and a previous-output echo large enough, combined with the
     * already-sent rubric/transcript, to overflow a 4096-token context window on retry - turning
     * one bad generation into a hard inference failure instead of a second chance to fix it.
     */
    private const val MAX_PREVIOUS_OUTPUT_CHARS = 1200
    private const val MAX_VALIDATION_ERRORS_CHARS = 800

    fun buildRetryPrompt(
        originalMessages: List<ChatMessage>,
        previousOutput: String,
        validationErrors: String
    ): List<ChatMessage> {
        val truncatedOutput = if (previousOutput.length > MAX_PREVIOUS_OUTPUT_CHARS) {
            previousOutput.take(MAX_PREVIOUS_OUTPUT_CHARS) + "... [truncated]"
        } else {
            previousOutput
        }
        val truncatedErrors = if (validationErrors.length > MAX_VALIDATION_ERRORS_CHARS) {
            validationErrors.take(MAX_VALIDATION_ERRORS_CHARS) + "... [and more validation errors, truncated]"
        } else {
            validationErrors
        }

        val messages = originalMessages.toMutableList()
        messages.add(ChatMessage(ChatRole.ASSISTANT, truncatedOutput))
        messages.add(
            ChatMessage(
                ChatRole.USER,
                "Your previous evaluation output failed strict validation:\n$truncatedErrors\n\n" +
                        "Please regenerate the entire JSON evaluation. " +
                        "CRITICAL: Ensure every quote in 'evidence' matches the speaker transcript verbatim (character for character, case-insensitive), " +
                        "all dimension bands are integers 1-5, 'exercise_id' is one of the available exercises, 'improved_example' rewrites only a single passage, " +
                        "and every rubric dimension key appears exactly once, either scored in 'dimensions' or listed in 'not_assessable'."
            )
        )
        return messages
    }
}
