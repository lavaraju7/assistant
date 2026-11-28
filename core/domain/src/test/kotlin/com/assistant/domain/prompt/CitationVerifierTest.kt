package com.assistant.domain.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CitationVerifierTest {

    private val supplied = listOf(
        EvidenceChunk(sourceIndex = 1, title = "Doc A", text = "text a"),
        EvidenceChunk(sourceIndex = 2, title = "Doc B", text = "text b")
    )

    @Test
    fun testValidCitationIsKeptAndLabelsFromLibrary() {
        val result = CitationVerifier.verify("Indexes speed up reads [S1].", supplied)

        assertEquals("Indexes speed up reads [S1].", result.cleanedText)
        assertEquals(SourceLabel.FROM_LIBRARY, result.sourceLabel)
        assertEquals(setOf(1), result.citedSourceIndices)
    }

    @Test
    fun testOutOfRangeCitationIsStrippedAndLabelsModelKnowledge() {
        val result = CitationVerifier.verify("This claims a source [S9] that was never supplied.", supplied)

        assertTrue("[S9]" !in result.cleanedText)
        assertEquals(SourceLabel.MODEL_KNOWLEDGE, result.sourceLabel)
        assertTrue(result.citedSourceIndices.isEmpty())
    }

    @Test
    fun testNoMarkersAtAllLabelsModelKnowledge() {
        val result = CitationVerifier.verify("A plain answer with no citation markers.", supplied)

        assertEquals("A plain answer with no citation markers.", result.cleanedText)
        assertEquals(SourceLabel.MODEL_KNOWLEDGE, result.sourceLabel)
    }

    @Test
    fun testMixOfValidAndInvalidKeepsOnlyValid() {
        val result = CitationVerifier.verify("First point [S1]. Second, fabricated point [S7].", supplied)

        assertTrue("[S1]" in result.cleanedText)
        assertTrue("[S7]" !in result.cleanedText)
        assertEquals(SourceLabel.FROM_LIBRARY, result.sourceLabel)
        assertEquals(setOf(1), result.citedSourceIndices)
    }

    @Test
    fun testNoEvidenceSuppliedStripsAnyMarkerPresent() {
        val result = CitationVerifier.verify("Something cites [S1] with nothing supplied.", emptyList())

        assertTrue("[S1]" !in result.cleanedText)
        assertEquals(SourceLabel.MODEL_KNOWLEDGE, result.sourceLabel)
    }

    @Test
    fun testMultipleValidCitationsAreAllKeptAndCounted() {
        val result = CitationVerifier.verify("Point one [S1]. Point two [S2].", supplied)

        assertTrue("[S1]" in result.cleanedText && "[S2]" in result.cleanedText)
        assertEquals(setOf(1, 2), result.citedSourceIndices)
        assertEquals(SourceLabel.FROM_LIBRARY, result.sourceLabel)
    }
}
