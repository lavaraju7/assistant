package com.assistant.domain.knowledge

import com.assistant.domain.common.DomainResult

/**
 * TXT and Markdown parser (ARCHITECTURE.md section 10): read as UTF-8; for Markdown, `#`..`######`
 * headings become section titles and split the document into sections.
 */
class TextDocumentParser(override val format: DocumentFormat) : DocumentParser {

    init {
        require(format == DocumentFormat.TXT || format == DocumentFormat.MARKDOWN) {
            "TextDocumentParser only supports TXT or MARKDOWN, got $format"
        }
    }

    private val headingPattern = Regex("^(#{1,6})\\s+(.+)$")

    override fun parse(bytes: ByteArray): DomainResult<ParsedDocument> {
        checkSizeLimit(bytes.size.toLong()).let { if (it is DomainResult.Failure) return it }

        val text = String(bytes, Charsets.UTF_8)
        if (text.isBlank()) {
            return DomainResult.Failure("Document is empty")
        }
        if (format == DocumentFormat.TXT) {
            return DomainResult.Success(ParsedDocument(listOf(ParsedSection(title = null, text = text.trim()))))
        }

        val sections = mutableListOf<ParsedSection>()
        var currentTitle: String? = null
        val currentBody = StringBuilder()

        fun flush() {
            val body = currentBody.toString().trim()
            if (body.isNotEmpty() || currentTitle != null) {
                sections.add(ParsedSection(title = currentTitle, text = body))
            }
            currentBody.clear()
        }

        for (line in text.lineSequence()) {
            val heading = headingPattern.find(line)
            if (heading != null) {
                flush()
                currentTitle = heading.groupValues[2].trim()
            } else {
                currentBody.appendLine(line)
            }
        }
        flush()

        if (sections.isEmpty()) {
            return DomainResult.Failure("Document has no readable content")
        }
        val firstHeading = sections.firstNotNullOfOrNull { it.title?.takeIf(String::isNotBlank) }
        return DomainResult.Success(ParsedDocument(sections, metadata = DocumentMetadata(title = firstHeading)))
    }
}
