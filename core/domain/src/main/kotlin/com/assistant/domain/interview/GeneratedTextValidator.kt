package com.assistant.domain.interview

import com.assistant.domain.common.PsychologicalLanguage

/**
 * Checks model-written interview text (questions, follow-ups, challenges, hints) before it is
 * shown or stored (Hard Rule 4). Rejects blank text, runaway output and Hard Rule 7 language
 * (PRAGMA_FINDINGS F12).
 */
object GeneratedTextValidator {

    /** Longest question or hint accepted; a 256-token reply is about 1,000 characters. */
    const val MAX_CHARS = 1_200

    sealed interface Result {
        data class Valid(val text: String) : Result
        data class Invalid(val reason: String) : Result
    }

    fun validate(raw: String): Result {
        val text = raw.trim()
        if (text.isEmpty()) return Result.Invalid("the model returned no text")
        if (text.length > MAX_CHARS) return Result.Invalid("the model's text was too long (${text.length} characters)")
        PsychologicalLanguage.firstTermIn(text)?.let { term ->
            return Result.Invalid("the model's text judged the person ('$term')")
        }
        return Result.Valid(text)
    }
}

/** Model output that stayed invalid after one retry; becomes a typed failure for the caller. */
class InvalidGeneratedTextException(reason: String) : IllegalStateException("Generated text rejected: $reason")
