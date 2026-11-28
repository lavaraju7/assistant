package com.assistant.domain.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentChunkerTest {

    private val chunker = DocumentChunker(targetTokens = 20, overlapTokens = 5)

    @Test
    fun testShortSectionProducesOneChunk() {
        val doc = ParsedDocument(listOf(ParsedSection(title = "Intro", text = "one two three four five.")))
        val chunks = chunker.chunk("doc-1", doc)

        assertEquals(1, chunks.size)
        assertEquals("doc-1", chunks[0].documentId)
        assertEquals(0, chunks[0].index)
        assertEquals("Intro", chunks[0].sectionTitle)
        assertEquals("one two three four five.", chunks[0].text)
    }

    @Test
    fun testEmptyDocumentProducesNoChunks() {
        val chunks = chunker.chunk("doc-1", ParsedDocument(emptyList()))
        assertTrue(chunks.isEmpty())
    }

    @Test
    fun testParagraphsPackedUntilBudgetExceeded() {
        // Each paragraph is a handful of tokens; with target=20 several paragraphs should share a chunk.
        val paragraphs = (1..10).map { "word$it word$it word$it" }
        val doc = ParsedDocument(listOf(ParsedSection(title = null, text = paragraphs.joinToString("\n\n"))))
        val chunks = chunker.chunk("doc-1", doc)

        assertTrue("expected multiple chunks, got ${chunks.size}", chunks.size > 1)
        // No chunk should contain every paragraph.
        assertTrue(chunks.none { chunk -> paragraphs.all { chunk.text.contains(it) } })
    }

    @Test
    fun testConsecutiveChunksOverlap() {
        val paragraphs = (1..10).map { "word$it word$it word$it" }
        val doc = ParsedDocument(listOf(ParsedSection(title = null, text = paragraphs.joinToString("\n\n"))))
        val chunks = chunker.chunk("doc-1", doc)

        assertTrue(chunks.size >= 2)
        val firstWords = chunks[0].text.split(" ")
        val secondWords = chunks[1].text.split(" ")
        // overlapTokens=5, each test word is 1 heuristic token, so the last 5 words of chunk 1
        // should reappear verbatim at the start of chunk 2.
        val tailOfFirst = firstWords.takeLast(5)
        assertTrue(
            "expected chunk 2 to start with the tail of chunk 1 (overlap), got: ${secondWords.take(5)}",
            secondWords.take(5) == tailOfFirst
        )
    }

    @Test
    fun testOversizeParagraphIsHardSplitAcrossChunks() {
        val hugeParagraph = (1..100).joinToString(" ") { "word$it" }
        val doc = ParsedDocument(listOf(ParsedSection(title = null, text = hugeParagraph)))
        val chunks = chunker.chunk("doc-1", doc)

        assertTrue("expected the oversize paragraph to be hard-split", chunks.size > 1)
        // Every original word appears somewhere across the chunks, in order, nothing dropped.
        val reconstructed = chunks.joinToString(" ") { it.text }
        for (i in 1..100) {
            assertTrue(reconstructed.contains("word$i"))
        }
    }

    @Test
    fun testAttributionCarriesPageAndSectionTitle() {
        val doc = ParsedDocument(
            listOf(
                ParsedSection(title = null, text = "page one text here.", page = 1),
                ParsedSection(title = null, text = "page two text here.", page = 2)
            )
        )
        val chunks = chunker.chunk("doc-1", doc)

        assertEquals(2, chunks.size)
        assertEquals(1, chunks[0].page)
        assertEquals(2, chunks[1].page)
        assertEquals(0, chunks[0].index)
        assertEquals(1, chunks[1].index)
    }

    @Test
    fun testHeadingBoundaryStartsFreshChunkWithNoCrossSectionOverlap() {
        val doc = ParsedDocument(
            listOf(
                ParsedSection(title = "Section A", text = "alpha beta gamma delta epsilon."),
                ParsedSection(title = "Section B", text = "zeta eta theta iota kappa.")
            )
        )
        val chunks = chunker.chunk("doc-1", doc)

        assertEquals(2, chunks.size)
        assertEquals("Section A", chunks[0].sectionTitle)
        assertEquals("Section B", chunks[1].sectionTitle)
        // Section B's chunk must not contain any word from section A's text.
        assertTrue(listOf("alpha", "beta", "gamma", "delta", "epsilon").none { chunks[1].text.contains(it) })
    }
}
