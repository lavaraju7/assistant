package com.assistant.domain.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.6 Task 2 (SPEC KI4, decision 76). */
class RetrievalEligibilityTest {

    private fun candidate(status: DocumentStatus, modelId: String, title: String = "Doc") = RetrievalCandidate(
        EmbeddedChunk(DocumentChunk("d", 0, "S", 2, "text"), floatArrayOf(1f), modelId), title, status
    )

    @Test
    fun onlyReadyChunksWithTheInstalledModelAreRetrievable() {
        assertTrue(RetrievalEligibility.isRetrievable(candidate(DocumentStatus.READY, "bge"), "bge"))
        assertFalse(RetrievalEligibility.isRetrievable(candidate(DocumentStatus.READY, "minilm"), "bge"))
        DocumentStatus.entries.filter { it != DocumentStatus.READY }.forEach {
            assertFalse(it.name, RetrievalEligibility.isRetrievable(candidate(it, "bge"), "bge"))
        }
    }

    @Test
    fun selectedChunksCarryTheirDocumentTitle() {
        val selected = RetrievalEligibility.select(listOf(candidate(DocumentStatus.READY, "bge", "Guide.pdf")), "bge")
        assertEquals("Guide.pdf", selected.single().first.documentTitle)
        assertEquals("Guide.pdf · S · page 2", selected.single().first.attributionLabel())
    }

    @Test
    fun aReadyDocumentWithVectorsFromAnotherModelNeedsReindex() {
        assertTrue(RetrievalEligibility.needsReindex(DocumentStatus.READY, setOf("minilm"), "bge"))
        assertTrue(RetrievalEligibility.needsReindex(DocumentStatus.READY, setOf("bge", "minilm"), "bge"))
        assertFalse(RetrievalEligibility.needsReindex(DocumentStatus.READY, setOf("bge"), "bge"))
    }

    @Test
    fun nothingIsFlaggedWithoutAnEmbeddingModelOrForDocumentsNotReady() {
        assertFalse(RetrievalEligibility.needsReindex(DocumentStatus.READY, setOf("minilm"), null))
        assertFalse(RetrievalEligibility.needsReindex(DocumentStatus.FAILED, setOf("minilm"), "bge"))
        assertFalse(RetrievalEligibility.needsReindex(DocumentStatus.READY, emptySet(), "bge"))
    }

    @Test
    fun attributionLabelIsNeverEmpty() {
        assertEquals("Library passage", DocumentChunk("d", 0, null, null, "t").attributionLabel())
        assertEquals("S", DocumentChunk("d", 0, "S", null, "t").attributionLabel())
    }
}
