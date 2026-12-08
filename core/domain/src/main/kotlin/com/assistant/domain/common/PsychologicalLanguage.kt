package com.assistant.domain.common

/**
 * The single list of words about a person's psychology, personality or intelligence that no
 * stored or shown text may contain (Hard Rule 7, F6.9). Evaluation, learning memory and
 * generated interview text all check against this one list (PRAGMA_FINDINGS F13).
 */
object PsychologicalLanguage {

    val TERMS: Set<String> = setOf(
        "confident",
        "confidence",
        "nervous",
        "nervousness",
        "anxious",
        "anxiety",
        "shy",
        "shyness",
        "timid",
        "introvert",
        "introverted",
        "extrovert",
        "extroverted",
        "arrogant",
        "smart",
        "stupid",
        "personality",
        "psychological",
        "fearful",
        "insecure",
        "neurotic",
        "neuroticism"
    )

    /** One precompiled whole-word alternation, longest terms first (PRAGMA_FINDINGS O5). */
    private val matcher: Regex = Regex(
        TERMS.sortedByDescending { it.length }
            .joinToString(separator = "|", prefix = "\\b(?:", postfix = ")\\b") { Regex.escape(it) },
        RegexOption.IGNORE_CASE
    )

    /** The first forbidden term in [text], lower-cased, or null when there is none. */
    fun firstTermIn(text: String): String? =
        if (text.isBlank()) null else matcher.find(text)?.value?.lowercase()

    fun containsAny(text: String): Boolean = firstTermIn(text) != null
}
