package com.assistant.data.knowledge

import android.content.Context
import com.assistant.domain.common.DomainResult
import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentParser
import com.assistant.domain.knowledge.ParsedDocument
import com.assistant.domain.knowledge.ParsedSection
import com.assistant.domain.knowledge.checkSizeLimit
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream

/**
 * PDF parser (ARCHITECTURE.md section 10) using PdfBox-Android, position-sorted so multi-column
 * layouts read in the right order (confirmed M1, PROGRESS.md). One section per page for
 * attribution (F8.10). Scanned PDFs with no text layer are rejected; no OCR in Phase 1.
 */
class PdfDocumentParser(context: Context) : DocumentParser {
    override val format: DocumentFormat = DocumentFormat.PDF

    init {
        if (!PDFBoxResourceLoader.isReady()) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    override fun parse(bytes: ByteArray): DomainResult<ParsedDocument> {
        checkSizeLimit(bytes.size.toLong()).let { if (it is DomainResult.Failure) return it }

        val document = try {
            PDDocument.load(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            return DomainResult.Failure("Malformed PDF: ${e.message}", e)
        }

        return try {
            val pageCount = document.numberOfPages
            if (pageCount == 0) {
                return DomainResult.Failure("PDF has no pages")
            }

            val stripper = PDFTextStripper()
            stripper.sortByPosition = true

            val sections = mutableListOf<ParsedSection>()
            for (page in 1..pageCount) {
                stripper.startPage = page
                stripper.endPage = page
                val pageText = stripper.getText(document).trim()
                if (pageText.isNotEmpty()) {
                    sections.add(ParsedSection(title = null, text = pageText, page = page))
                }
            }

            if (sections.isEmpty()) {
                DomainResult.Failure("Scanned PDF with no text layer; OCR is not supported")
            } else {
                DomainResult.Success(ParsedDocument(sections))
            }
        } finally {
            document.close()
        }
    }
}
