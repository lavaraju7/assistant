package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceMatcherTest {

    private val transcript = "So we shipped the first version in March. Then we shipped the second version, and we learned a lot."

    private fun text(span: EvidenceSpan) = transcript.substring(span.start, span.end)

    @Test
    fun anExactQuoteIsFoundAtItsOffsets() {
        val span = EvidenceMatcher.find(transcript, "the first version in March")!!
        assertEquals("the first version in March", text(span))
    }

    @Test
    fun letterCaseDoesNotMatterAndTheOriginalTextIsKept() {
        val span = EvidenceMatcher.find(transcript, "THE FIRST VERSION")!!
        assertEquals("the first version", text(span))
    }

    @Test
    fun whiteSpaceDoesNotMatterInEitherText() {
        val spaced = "we  shipped\nthe   first version"
        val span = EvidenceMatcher.find(spaced, "we shipped the first  version")!!
        assertEquals(spaced, spaced.substring(span.start, span.end))
        assertEquals(transcript.indexOf("we shipped the first"), EvidenceMatcher.find(transcript, " we shipped the first ")!!.start)
    }

    @Test
    fun aQuoteThatIsNotInTheTranscriptHasNoHighlight() {
        assertNull(EvidenceMatcher.find(transcript, "the third version"))
        assertNull(EvidenceMatcher.find(transcript, "first version shipped"))
        assertTrue(EvidenceMatcher.highlights(transcript, listOf("not there", "also not")).isEmpty())
    }

    @Test
    fun aBlankQuoteMatchesNothing() {
        assertNull(EvidenceMatcher.find(transcript, ""))
        assertNull(EvidenceMatcher.find(transcript, "   "))
    }

    @Test
    fun aPhraseThatRepeatsIsFoundAtItsFirstOccurrence() {
        val span = EvidenceMatcher.find(transcript, "we shipped the")!!
        assertEquals(transcript.indexOf("we shipped the"), span.start)
        assertTrue(transcript.indexOf("we shipped the", span.end) > span.end)
    }

    @Test
    fun punctuationInTheQuoteIsPartOfTheMatch() {
        assertNull(EvidenceMatcher.find(transcript, "version in March Then"))
        assertEquals("March. Then", text(EvidenceMatcher.find(transcript, "March. Then")!!))
    }

    @Test
    fun regexCharactersInAQuoteAreLiteral() {
        val t = "Is it 3+3 (or 6)? Yes."
        assertEquals("3+3 (or 6)?", t.substring(EvidenceMatcher.find(t, "3+3 (or 6)?")!!.let { it.start }, EvidenceMatcher.find(t, "3+3 (or 6)?")!!.end))
        assertNull(EvidenceMatcher.find("333", "3+3"))
    }

    @Test
    fun highlightsAreInOrderAndOverlappingOnesAreJoined() {
        val spans = EvidenceMatcher.highlights(
            transcript,
            listOf("second version", "the first version in March", "first version", "version in March. Then we")
        )
        assertEquals(listOf("the first version in March. Then we", "second version"), spans.map { text(it) })
    }

    @Test
    fun noQuotesMeansNoHighlights() {
        assertTrue(EvidenceMatcher.highlights(transcript, emptyList()).isEmpty())
    }
}
