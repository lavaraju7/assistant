package com.assistant.domain.prompt

enum class SourceLabel(val displayLabel: String) {
    FROM_LIBRARY("From your library"),
    MODEL_KNOWLEDGE("Model knowledge")
}

data class CitationResult(
    val cleanedText: String,
    val sourceLabel: SourceLabel,
    val citedSourceIndices: Set<Int>
)

/**
 * F3.10: after generation, verify every `[S<n>]` marker in the reply refers to a chunk that was
 * actually supplied as `<retrieved_evidence>`; strip markers that don't (hallucinated or
 * out-of-range), and label the reply "From your library" only if at least one citation survives.
 */
object CitationVerifier {
    private val citationPattern = Regex("\\[S(\\d+)]")

    fun verify(rawText: String, suppliedEvidence: List<EvidenceChunk>): CitationResult {
        val suppliedIndices = suppliedEvidence.map { it.sourceIndex }.toSet()
        val citedIndices = mutableSetOf<Int>()

        val cleaned = citationPattern.replace(rawText) { match ->
            val index = match.groupValues[1].toIntOrNull()
            if (index != null && index in suppliedIndices) {
                citedIndices.add(index)
                match.value
            } else {
                ""
            }
        }

        val label = if (citedIndices.isNotEmpty()) SourceLabel.FROM_LIBRARY else SourceLabel.MODEL_KNOWLEDGE
        return CitationResult(
            cleanedText = cleaned.replace(Regex(" {2,}"), " ").trim(),
            sourceLabel = label,
            citedSourceIndices = citedIndices
        )
    }
}
