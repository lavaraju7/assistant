package com.assistant.domain.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.6 Task 3 (SPEC KI6, decision 75): measured facts only, each counted from the parsed text. */
class DocumentQualityTest {

    private val prose = (1..40).joinToString(" ") { "word$it" }.replace(Regex("\\d"), "") // letters only, 40 words

    private fun chunk(index: Int, text: String) = DocumentChunk("d", index, null, null, text)

    @Test
    fun countsCharactersWithoutWhitespaceAndRelatesThemToFileSize() {
        val document = ParsedDocument(listOf(ParsedSection(null, "ab cd\nef")))
        val quality = DocumentQuality.measure(12, document, listOf(chunk(0, "ab cd ef")))
        assertEquals(6, quality.extractedChars)
        assertEquals(0.5, quality.charsPerByte, 1e-9)
    }

    @Test
    fun emptyPagesAreTotalPagesMinusPagesWithText() {
        val document = ParsedDocument(
            sections = listOf(ParsedSection(null, "text", page = 1), ParsedSection(null, "more", page = 3)),
            pageCount = 5
        )
        val quality = DocumentQuality.measure(100, document, emptyList())
        assertEquals(5, quality.pageCount)
        assertEquals(3, quality.emptyPageCount)
    }

    @Test
    fun formatsWithoutPagesReportNoPageFacts() {
        val quality = DocumentQuality.measure(10, ParsedDocument(listOf(ParsedSection(null, "x"))), emptyList())
        assertNull(quality.pageCount)
        assertNull(quality.emptyPageCount)
    }

    @Test
    fun aPassageThatIsMostlySymbolsOrDigitsIsGarbled() {
        assertTrue(DocumentQuality.isGarbled("| 12 | 3.4 | %% | ## | 99 |"))
        assertTrue(DocumentQuality.isGarbled("   "))
        assertFalse(DocumentQuality.isGarbled("Caches keep hot data close, 2x faster."))
    }

    @Test
    fun countsGarbledAndShortPassagesAndHeadings() {
        val document = ParsedDocument(
            listOf(ParsedSection("Intro", prose), ParsedSection(null, prose), ParsedSection("  ", "x"))
        )
        val chunks = listOf(chunk(0, prose), chunk(1, "too short to help"), chunk(2, "#### 1234 ||| 5678 ####"))
        val quality = DocumentQuality.measure(1000, document, chunks)
        assertEquals(3, quality.chunkCount)
        assertEquals(1, quality.garbledChunkCount)
        assertEquals(2, quality.shortChunkCount)
        assertEquals(1, quality.headingCount) // a blank title is not a heading
        assertEquals(DocumentQuality.QUALITY_VERSION, quality.qualityVersion)
    }

    @Test
    fun anEmptyFileHasNoTextPerByteRatherThanDividingByZero() {
        assertEquals(0.0, DocumentQuality.measure(0, ParsedDocument(emptyList()), emptyList()).charsPerByte, 0.0)
    }
}
