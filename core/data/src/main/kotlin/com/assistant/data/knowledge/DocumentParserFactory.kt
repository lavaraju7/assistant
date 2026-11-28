package com.assistant.data.knowledge

import android.content.Context
import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentParser
import com.assistant.domain.knowledge.JsonDocumentParser
import com.assistant.domain.knowledge.TextDocumentParser
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Picks the right [DocumentParser] for a format; EPUB/PDF need Android, so this lives in :core:data (rule 9). */
@Singleton
class DocumentParserFactory @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun forFormat(format: DocumentFormat): DocumentParser = when (format) {
        DocumentFormat.TXT -> TextDocumentParser(DocumentFormat.TXT)
        DocumentFormat.MARKDOWN -> TextDocumentParser(DocumentFormat.MARKDOWN)
        DocumentFormat.JSON -> JsonDocumentParser()
        DocumentFormat.EPUB -> EpubDocumentParser()
        DocumentFormat.PDF -> PdfDocumentParser(context)
    }

    companion object {
        fun formatForFileName(fileName: String): DocumentFormat? = when (fileName.substringAfterLast('.', "").lowercase()) {
            "txt" -> DocumentFormat.TXT
            "md", "markdown" -> DocumentFormat.MARKDOWN
            "json" -> DocumentFormat.JSON
            "epub" -> DocumentFormat.EPUB
            "pdf" -> DocumentFormat.PDF
            else -> null
        }
    }
}
