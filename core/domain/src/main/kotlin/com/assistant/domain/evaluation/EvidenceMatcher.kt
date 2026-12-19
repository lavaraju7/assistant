package com.assistant.domain.evaluation

/** A passage of the transcript, as character offsets into the original text; [end] is exclusive. */
data class EvidenceSpan(val start: Int, val end: Int) {
    init {
        require(start in 0..end) { "A span starts at or before its end" }
    }
}

/**
 * Finds the quotes the AI cited inside the transcript, to highlight them (PLAN.md U3d, UX redesign
 * 3.6). Only an exact match is highlighted: the same words, ignoring letter case and how much
 * white space separates them, which is also how the validator checked the quote (EvaluationValidator).
 * A quote that does not match gets no highlight and nothing nearby is guessed at, so a highlight
 * always shows words the user really said.
 */
object EvidenceMatcher {

    private val whitespaceRun = Regex("\\s+")

    /**
     * Where [quote] first occurs in [transcript], or null for a blank quote or no exact match. When a
     * phrase occurs more than once the first is returned: the model cites no position, so no later
     * one is more likely.
     */
    fun find(transcript: String, quote: String): EvidenceSpan? {
        val words = quote.trim().split(whitespaceRun).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val pattern = words.joinToString("\\s+") { Regex.escape(it) }
        val match = Regex(pattern, setOf(RegexOption.IGNORE_CASE)).find(transcript) ?: return null
        return EvidenceSpan(match.range.first, match.range.last + 1)
    }

    /**
     * The passages of [transcript] to highlight for [quotes], in order, with overlapping or touching
     * ones joined so each character is highlighted once. Quotes with no exact match add nothing.
     */
    fun highlights(transcript: String, quotes: Collection<String>): List<EvidenceSpan> {
        val found = quotes.mapNotNull { find(transcript, it) }.sortedBy { it.start }
        val merged = mutableListOf<EvidenceSpan>()
        for (span in found) {
            val last = merged.lastOrNull()
            if (last != null && span.start <= last.end) {
                merged[merged.lastIndex] = EvidenceSpan(last.start, maxOf(last.end, span.end))
            } else {
                merged += span
            }
        }
        return merged
    }
}
