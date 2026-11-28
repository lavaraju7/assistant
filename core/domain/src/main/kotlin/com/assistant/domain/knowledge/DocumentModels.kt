package com.assistant.domain.knowledge

import com.assistant.domain.common.DomainResult

/** Formats the knowledge library can import (F8, ARCHITECTURE.md section 10). */
enum class DocumentFormat {
    TXT, MARKDOWN, JSON, EPUB, PDF
}

/** 50 MB per-file limit (ARCHITECTURE.md section 10). */
const val MAX_DOCUMENT_BYTES: Long = 50L * 1024 * 1024

/**
 * One titled unit of a parsed document, in reading order, kept separate so the chunker can
 * split on section boundaries and attribute each chunk to a page/chapter (F8.10, F8.11).
 */
data class ParsedSection(
    val title: String?,
    val text: String,
    val page: Int? = null
)

data class ParsedDocument(val sections: List<ParsedSection>)

/** One parser per [DocumentFormat]; implementations live in :core:domain (TXT/MD/JSON, pure JVM) or :core:data (EPUB/PDF). */
interface DocumentParser {
    val format: DocumentFormat
    fun parse(bytes: ByteArray): DomainResult<ParsedDocument>
}

fun checkSizeLimit(sizeBytes: Long): DomainResult<Unit> =
    if (sizeBytes > MAX_DOCUMENT_BYTES) {
        DomainResult.Failure("File is ${sizeBytes}B, exceeds the $MAX_DOCUMENT_BYTES B limit")
    } else {
        DomainResult.Success(Unit)
    }
