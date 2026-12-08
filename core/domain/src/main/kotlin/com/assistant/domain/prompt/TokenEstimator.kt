package com.assistant.domain.prompt

fun interface Tokenizer {
    fun countTokens(text: String): Int
}

/**
 * Standard pure JVM token estimator.
 * Calibrated against standard BPE/SentencePiece tokenizers on English text (~1.3 tokens per word + punctuation).
 */
class HeuristicTokenizer : Tokenizer {

    /**
     * Word and punctuation counts. They add up exactly across text joined with whitespace, so
     * a caller trimming lines to a budget can count each line once (PRAGMA_FINDINGS O6).
     */
    data class Counts(val words: Int, val specialChars: Int) {
        operator fun plus(other: Counts) = Counts(words + other.words, specialChars + other.specialChars)
        operator fun minus(other: Counts) = Counts(words - other.words, specialChars - other.specialChars)
        val tokens: Int get() = maxOf(1, (words * 1.3 + specialChars * 0.4).toInt())

        companion object {
            val ZERO = Counts(0, 0)
        }
    }

    fun counts(text: String): Counts = Counts(
        words = text.split(whitespaceRun).count { it.isNotEmpty() },
        specialChars = text.count { !it.isLetterOrDigit() && !it.isWhitespace() }
    )

    override fun countTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return counts(text).tokens
    }

    private companion object {
        val whitespaceRun = Regex("\\s+")
    }
}
