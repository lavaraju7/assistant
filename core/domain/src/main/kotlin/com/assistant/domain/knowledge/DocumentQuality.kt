package com.assistant.domain.knowledge

import kotlinx.serialization.Serializable

private val WHITESPACE = Regex("\\s+")

/**
 * Facts a file states about itself (F8.3, P2.6 Task 3): EPUB OPF, PDF document information, or a
 * Markdown document's first heading. Absent when the format has none. Imported text is data
 * (Hard Rule 8): these are shown, never placed in a prompt as instructions.
 */
@Serializable
data class DocumentMetadata(
    val title: String? = null,
    val author: String? = null,
    /** As the file states it (EPUB `dc:date`) or ISO `yyyy-MM-dd` (PDF creation date). */
    val date: String? = null
) {
    val isEmpty: Boolean get() = title == null && author == null && date == null
}

/**
 * Measured facts about how well a document was read (P2.6 Task 3, SPEC KI6, decision 75). Every
 * field is counted, none is judged: there is no overall score and no AI rating. A change to any
 * definition bumps [QUALITY_VERSION].
 *
 * @property fileBytes Size of the imported file.
 * @property extractedChars Characters of text read from it, whitespace excluded.
 * @property pageCount Pages in the file (PDF only).
 * @property emptyPageCount Pages that yielded no text, usually scanned images (PDF only).
 * @property chunkCount Passages the document was split into.
 * @property garbledChunkCount Passages where under half of the non-space characters are letters
 *   (typical of broken extraction, tables flattened to symbols, or encoding errors).
 * @property shortChunkCount Passages with fewer than [SHORT_CHUNK_WORDS] words, which carry little
 *   context when retrieved.
 * @property headingCount Sections with a heading (Markdown headings; other formats have none).
 */
@Serializable
data class DocumentQuality(
    val qualityVersion: Int = QUALITY_VERSION,
    val fileBytes: Long,
    val extractedChars: Int,
    val pageCount: Int? = null,
    val emptyPageCount: Int? = null,
    val chunkCount: Int,
    val garbledChunkCount: Int,
    val shortChunkCount: Int,
    val headingCount: Int
) {
    /** Characters of text per file byte; very low for image-heavy files or failed extraction. */
    val charsPerByte: Double get() = if (fileBytes == 0L) 0.0 else extractedChars.toDouble() / fileBytes

    companion object {
        const val QUALITY_VERSION = 1
        const val SHORT_CHUNK_WORDS = 25
        const val GARBLED_LETTER_RATIO = 0.5

        fun measure(fileBytes: Long, document: ParsedDocument, chunks: List<DocumentChunk>): DocumentQuality {
            val pagesWithText = document.sections.mapNotNull { section -> section.page.takeIf { section.text.isNotBlank() } }.toSet()
            return DocumentQuality(
                fileBytes = fileBytes,
                extractedChars = document.sections.sumOf { section -> section.text.count { !it.isWhitespace() } },
                pageCount = document.pageCount,
                emptyPageCount = document.pageCount?.let { (it - pagesWithText.size).coerceAtLeast(0) },
                chunkCount = chunks.size,
                garbledChunkCount = chunks.count { isGarbled(it.text) },
                shortChunkCount = chunks.count { wordCount(it.text) < SHORT_CHUNK_WORDS },
                headingCount = document.sections.count { !it.title.isNullOrBlank() }
            )
        }

        internal fun isGarbled(text: String): Boolean {
            val visible = text.filterNot { it.isWhitespace() }
            if (visible.isEmpty()) return true
            return visible.count { it.isLetter() }.toDouble() / visible.length < GARBLED_LETTER_RATIO
        }

        private fun wordCount(text: String): Int = text.split(WHITESPACE).count { it.isNotEmpty() }
    }
}
