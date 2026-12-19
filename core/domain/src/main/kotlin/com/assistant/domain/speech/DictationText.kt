package com.assistant.domain.speech

/** What a dictated field holds, which decides how spoken words are put into it (CC12). */
enum class DictationFit {
    /** A name, title, search or one word: the spoken words replace the text, without end punctuation. */
    LINE,

    /** Free text: the spoken words are added after what is already there. */
    TEXT
}

/**
 * Turns recogniser output into text for a field (CC12). Pure; the recogniser's words are data
 * (AGENTS.md rule 8), so nothing here acts on them.
 */
object DictationText {

    /** Sound tags a recogniser writes for non-speech, such as `[BLANK_AUDIO]`, `(music)` or `*cough*`. */
    private val SOUND_TAG = Regex("""\[[^\]]*]|\([^)]*\)|\*[^*]*\*""")
    private val SPACES = Regex("""\s+""")
    private const val END_PUNCTUATION = ".,;:!?…"

    /** The spoken words without sound tags and extra spaces; empty when no words were heard. */
    fun clean(raw: String, fit: DictationFit): String {
        val words = SOUND_TAG.replace(raw, " ").replace(SPACES, " ").trim()
        return when (fit) {
            DictationFit.TEXT -> words
            DictationFit.LINE -> words.trimEnd { it in END_PUNCTUATION || it.isWhitespace() }
        }
    }

    /** The field text after [spoken] (already cleaned) is dictated into it. A blank [spoken] changes nothing. */
    fun insert(existing: String, spoken: String, fit: DictationFit): String {
        if (spoken.isBlank()) return existing
        return when (fit) {
            DictationFit.LINE -> spoken
            DictationFit.TEXT -> when {
                existing.isBlank() -> spoken
                existing.last().isWhitespace() -> existing + spoken
                else -> "$existing $spoken"
            }
        }
    }
}
