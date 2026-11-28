package com.assistant.domain.prompt

fun interface Tokenizer {
    fun countTokens(text: String): Int
}

/**
 * Standard pure JVM token estimator.
 * Calibrated against standard BPE/SentencePiece tokenizers on English text (~1.3 tokens per word + punctuation).
 */
class HeuristicTokenizer : Tokenizer {
    override fun countTokens(text: String): Int {
        if (text.isEmpty()) return 0
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val specialChars = text.count { !it.isLetterOrDigit() && !it.isWhitespace() }
        return maxOf(1, (words.size * 1.3 + specialChars * 0.4).toInt())
    }
}
