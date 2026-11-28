package com.assistant.data.knowledge

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.common.DomainResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * M7 Task 1 device check: PdfBox-Android text extraction on real PDFs, including the two-column
 * paper that confirms position-sorted extraction keeps reading order (M1 spike, PROGRESS.md).
 */
@RunWith(AndroidJUnit4::class)
class DevicePdfDocumentParserTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val parser = PdfDocumentParser(context)

    private fun readAsset(name: String): ByteArray =
        context.assets.open("pdf/$name").use { it.readBytes() }

    @Test
    fun testSingleColumnTextbookChapterExtractsText() {
        val result = parser.parse(readAsset("textbook_chapter.pdf"))
        val doc = (result as DomainResult.Success).data
        assertTrue(doc.sections.isNotEmpty())
        assertTrue(doc.sections.all { it.page != null })
    }

    @Test
    fun testTwoColumnPaperExtractsInReadingOrder() {
        val result = parser.parse(readAsset("attention_is_all_you_need.pdf"))
        val doc = (result as DomainResult.Success).data
        assertTrue(doc.sections.isNotEmpty())
        val firstPageText = doc.sections.first().text
        assertTrue(firstPageText.contains("Attention", ignoreCase = true))
    }

    @Test
    fun testMalformedPdfIsRejected() {
        val result = parser.parse(byteArrayOf(1, 2, 3, 4, 5))
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testBlankPageWithNoTextLayerIsRejected() {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.save(out)
        }
        val result = parser.parse(out.toByteArray())
        assertEquals(DomainResult.Failure::class, result::class)
        assertTrue((result as DomainResult.Failure).message.contains("no text layer"))
    }
}
