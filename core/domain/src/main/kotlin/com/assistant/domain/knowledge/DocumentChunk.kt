package com.assistant.domain.knowledge

/**
 * One retrieval unit, attributed back to its document and location (F8.10, F8.11).
 * [documentTitle] is not stored on the chunk; retrieval fills it from the document (KI4).
 */
data class DocumentChunk(
    val documentId: String,
    val index: Int,
    val sectionTitle: String?,
    val page: Int?,
    val text: String,
    val documentTitle: String? = null
) {
    /** "Title · section · page N" for the prompt's evidence titles; never empty. */
    fun attributionLabel(): String =
        listOfNotNull(documentTitle, sectionTitle, page?.let { "page $it" })
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "Library passage" }
}
