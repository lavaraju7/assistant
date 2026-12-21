package com.assistant.feature.knowledge

import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.KnowledgeDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M11 Task 9 (SPEC.md S6, decision 34): folders are the existing categories; search covers everything. */
class KnowledgeLibraryUiStateTest {

    private fun doc(id: String, title: String, category: String) = KnowledgeDocument(
        id = id, title = title, category = category, format = DocumentFormat.entries.first(),
        path = "/docs/$id", status = DocumentStatus.READY, createdAtMs = 1
    )

    private val docs = listOf(
        doc("1", "CAP theorem notes", "technical knowledge"),
        doc("2", "Indexes", "Technical Knowledge"), // stored with different case
        doc("3", "STAR examples", "storytelling"),
        doc("4", "Old import", "misc")              // outside the F8.14 list
    )

    @Test
    fun foldersAreTheSixCategoriesInOrderWithCountsPlusOtherWhenNeeded() {
        val folders = KnowledgeLibraryUiState(documents = docs).folders
        assertEquals(KNOWLEDGE_CATEGORIES + OTHER_FOLDER, folders.map { it.category })
        assertEquals(2, folders.first { it.category == "technical knowledge" }.documentCount)
        assertEquals(1, folders.first { it.category == OTHER_FOLDER }.documentCount)
        assertEquals(0, folders.first { it.category == "user notes" }.documentCount)
    }

    @Test
    fun noOtherFolderWhenEveryDocumentHasAKnownCategory() {
        val folders = KnowledgeLibraryUiState(documents = docs.take(3)).folders
        assertEquals(KNOWLEDGE_CATEGORIES, folders.map { it.category })
    }

    @Test
    fun theFolderListShowsNoDocumentsUntilAFolderIsOpened() {
        val state = KnowledgeLibraryUiState(documents = docs)
        assertTrue(state.showFolders)
        assertTrue(state.visibleDocuments.isEmpty())
    }

    @Test
    fun anOpenedFolderShowsOnlyItsDocuments() {
        val state = KnowledgeLibraryUiState(documents = docs, openedFolder = "technical knowledge")
        assertFalse(state.showFolders)
        assertEquals(setOf("1", "2"), state.visibleDocuments.map { it.id }.toSet())
        assertEquals(listOf("4"), state.copy(openedFolder = OTHER_FOLDER).visibleDocuments.map { it.id })
    }

    @Test
    fun searchCoversEveryFolderEvenWhileOneIsOpen() {
        val state = KnowledgeLibraryUiState(documents = docs, openedFolder = "technical knowledge", searchQuery = "star")
        assertFalse(state.showFolders)
        assertEquals(listOf("3"), state.visibleDocuments.map { it.id })
    }

    @Test
    fun firstUseOnlyWhenLoadedWithNoDocumentsAndNoSearch() {
        assertFalse("not before the stored documents are read", KnowledgeLibraryUiState().showFirstUse)
        assertTrue(KnowledgeLibraryUiState(isLoaded = true).showFirstUse)
        assertFalse(KnowledgeLibraryUiState(isLoaded = true, documents = docs).showFirstUse)
        assertFalse("a search with no hits is not first use", KnowledgeLibraryUiState(isLoaded = true, searchQuery = "x").showFirstUse)
    }
}
