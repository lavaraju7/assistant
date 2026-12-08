package com.assistant.domain.knowledge

import com.assistant.domain.common.DomainResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TextDocumentParserTest {

    @Test
    fun testTxtParsesAsSingleSection() {
        val result = TextDocumentParser(DocumentFormat.TXT).parse("hello world".toByteArray())
        val doc = (result as DomainResult.Success).data
        assertEquals(1, doc.sections.size)
        assertEquals("hello world", doc.sections[0].text)
        assertEquals(null, doc.sections[0].title)
    }

    @Test
    fun testMarkdownHeadingsBecomeSectionTitles() {
        val markdown = """
            Intro text before any heading.

            # First Heading
            Body one.

            ## Second Heading
            Body two.
        """.trimIndent()

        val result = TextDocumentParser(DocumentFormat.MARKDOWN).parse(markdown.toByteArray())
        val doc = (result as DomainResult.Success).data

        assertEquals(3, doc.sections.size)
        assertEquals(null, doc.sections[0].title)
        assertTrue(doc.sections[0].text.contains("Intro text"))
        assertEquals("First Heading", doc.sections[1].title)
        assertTrue(doc.sections[1].text.contains("Body one"))
        assertEquals("Second Heading", doc.sections[2].title)
        assertTrue(doc.sections[2].text.contains("Body two"))
    }

    @Test
    fun markdownTitleMetadataIsTheFirstHeadingAndPlainTextHasNone() {
        val markdown = TextDocumentParser(DocumentFormat.MARKDOWN).parse("intro\n# First\nbody\n# Second\nmore".toByteArray())
        assertEquals("First", (markdown as DomainResult.Success).data.metadata.title)
        val txt = TextDocumentParser(DocumentFormat.TXT).parse("# Not a heading in TXT".toByteArray())
        assertTrue((txt as DomainResult.Success).data.metadata.isEmpty)
    }

    @Test
    fun testEmptyDocumentIsRejected() {
        val result = TextDocumentParser(DocumentFormat.TXT).parse("   \n  ".toByteArray())
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testOversizeDocumentIsRejected() {
        val oversized = ByteArray((MAX_DOCUMENT_BYTES + 1).toInt())
        val result = TextDocumentParser(DocumentFormat.TXT).parse(oversized)
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testRejectsWrongFormat() {
        try {
            TextDocumentParser(DocumentFormat.PDF)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}
