package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

/**
 * Configurable filler word lexicon (F6.5).
 *
 * Entries are split into:
 * - [unambiguous]: Words that always indicate fillers (e.g. "um", "uh", "hmm", "er").
 * - [contextDependent]: Words that only count as fillers in specific syntactic or prosodic positions
 *   (e.g. sentence-initial "so", or words set off by pauses of >= 150 ms on both sides).
 */
@Serializable
data class FillerLexicon(
    val unambiguous: Set<String> = DEFAULT_UNAMBIGUOUS,
    val contextDependent: Set<String> = DEFAULT_CONTEXT_DEPENDENT
) {
    fun withAddedUnambiguous(word: String): FillerLexicon {
        val clean = word.trim().lowercase()
        if (clean.isBlank()) return this
        return copy(unambiguous = unambiguous + clean)
    }

    fun withAddedContextDependent(phrase: String): FillerLexicon {
        val clean = phrase.trim().lowercase()
        if (clean.isBlank()) return this
        return copy(contextDependent = contextDependent + clean)
    }

    fun withRemoved(phrase: String): FillerLexicon {
        val clean = phrase.trim().lowercase()
        return copy(
            unambiguous = unambiguous - clean,
            contextDependent = contextDependent - clean
        )
    }

    fun isUnambiguous(word: String): Boolean {
        return unambiguous.contains(word.trim().lowercase())
    }

    fun isContextDependent(phrase: String): Boolean {
        return contextDependent.contains(phrase.trim().lowercase())
    }

    companion object {
        val DEFAULT_UNAMBIGUOUS: Set<String> = setOf("um", "uh", "hmm", "er")
        val DEFAULT_CONTEXT_DEPENDENT: Set<String> = setOf("like", "so", "actually", "basically", "you know")

        val DEFAULT = FillerLexicon()
    }
}
