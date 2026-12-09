package com.assistant.feature.knowledge

import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentImporter
import com.assistant.domain.knowledge.DocumentMetadata
import com.assistant.domain.knowledge.DocumentQuality
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.EmbeddedChunk
import com.assistant.domain.knowledge.IndexingProgress
import com.assistant.domain.knowledge.KnowledgeDocument
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.knowledge.RetrievalCandidate
import com.assistant.domain.model.ModelRole
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.installedModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/** PRAGMA_FINDINGS G3: the knowledge library's list, re-index flags, import progress and reader. */
@OptIn(ExperimentalCoroutinesApi::class)
class KnowledgeLibraryViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeKnowledge : KnowledgeRepository {
        val documents = MutableStateFlow<List<KnowledgeDocument>>(emptyList())
        val chunks = mutableMapOf<String, List<EmbeddedChunk>>()
        val deleted = mutableListOf<String>()
        override fun observeDocuments(): Flow<List<KnowledgeDocument>> = documents
        override suspend fun getDocument(id: String) = documents.value.firstOrNull { it.id == id }
        override suspend fun saveDocument(document: KnowledgeDocument) { documents.value = documents.value + document }
        override suspend fun updateStatus(id: String, status: DocumentStatus, failureReason: String?) = Unit
        override suspend fun saveAnalysis(id: String, metadata: DocumentMetadata, quality: DocumentQuality) = Unit
        override suspend fun getChunks(documentId: String) = chunks[documentId].orEmpty()
        override suspend fun getRetrievalCandidates(): List<RetrievalCandidate> = emptyList()
        override suspend fun getChunkEmbeddingModelIds() =
            chunks.mapValues { (_, list) -> list.map { it.embeddingModelId }.toSet() }
        override suspend fun saveChunks(chunks: List<EmbeddedChunk>) = Unit
        override suspend fun clearChunks(documentId: String) { chunks.remove(documentId) }
        override suspend fun deleteDocument(id: String) {
            deleted += id
            documents.value = documents.value.filterNot { it.id == id }
        }
    }

    /** Replays [steps]; when [hold] is set, waits on it before the last step. Records every call. */
    private class FakeImporter : DocumentImporter {
        var steps: List<IndexingProgress> = emptyList()
        var hold: CompletableDeferred<Unit>? = null
        val imports = mutableListOf<Triple<String, String, InputStream>>()
        val reindexed = mutableListOf<String>()
        override fun import(pickedName: String, category: String, inputStream: InputStream) =
            replay().also { imports += Triple(pickedName, category, inputStream) }
        override fun reindex(documentId: String) = replay().also { reindexed += documentId }
        private fun replay() = flow {
            steps.forEachIndexed { i, step ->
                if (i == steps.lastIndex) hold?.await()
                emit(step)
            }
        }
    }

    private val knowledge = FakeKnowledge()
    private val importer = FakeImporter()
    private val models = FakeModelRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = KnowledgeLibraryViewModel(knowledge, importer, models)

    private fun doc(id: String, createdAtMs: Long, status: DocumentStatus = DocumentStatus.READY) =
        KnowledgeDocument(id, "$id.md", "user notes", DocumentFormat.MARKDOWN, "/docs/$id", status, createdAtMs = createdAtMs)

    private fun chunk(documentId: String, index: Int, modelId: String = "emb-1") =
        EmbeddedChunk(DocumentChunk(documentId, index, null, null, "passage $index"), FloatArray(2), modelId)

    @Test
    fun documentsAreListedNewestFirstAndFollowChanges() = runTest(dispatcher) {
        knowledge.documents.value = listOf(doc("old", 1), doc("new", 2))
        val vm = viewModel().also { advanceUntilIdle() }
        assertEquals(listOf("new", "old"), vm.uiState.value.documents.map { it.id })

        knowledge.documents.value = knowledge.documents.value + doc("newest", 3)
        advanceUntilIdle()
        assertEquals(listOf("newest", "new", "old"), vm.uiState.value.documents.map { it.id })
    }

    @Test
    fun readyDocumentsEmbeddedWithAnotherModelAreFlaggedAndClearedWhenItIsBack() = runTest(dispatcher) {
        knowledge.documents.value = listOf(doc("a", 1), doc("b", 2), doc("pending", 3, DocumentStatus.INDEXING))
        knowledge.chunks["a"] = listOf(chunk("a", 0, "emb-1"))
        knowledge.chunks["b"] = listOf(chunk("b", 0, "emb-2"))
        knowledge.chunks["pending"] = listOf(chunk("pending", 0, "emb-2"))
        models.models.value = listOf(installedModel(ModelRole.EMBEDDING, id = "emb-1"))
        val vm = viewModel().also { advanceUntilIdle() }

        assertEquals(setOf("b"), vm.uiState.value.reindexNeededIds)

        models.models.value = listOf(installedModel(ModelRole.EMBEDDING, id = "emb-2"))
        advanceUntilIdle()
        assertEquals("a model change recomputes the flags", setOf("a"), vm.uiState.value.reindexNeededIds)

        models.models.value = emptyList()
        advanceUntilIdle()
        assertTrue("no embedding model, nothing to re-index against", vm.uiState.value.reindexNeededIds.isEmpty())
    }

    @Test
    fun importShowsProgressThenAReadyMessage() = runTest(dispatcher) {
        importer.steps = listOf(
            IndexingProgress.Started("d1"),
            IndexingProgress.Embedding("d1", 2, 5),
            IndexingProgress.Completed("d1", 5)
        )
        importer.hold = CompletableDeferred()
        val vm = viewModel().also { advanceUntilIdle() }
        val stream = ByteArrayInputStream("# Notes".toByteArray())

        vm.importFile("notes.md", "user notes", stream)
        advanceUntilIdle()
        assertEquals("d1", vm.uiState.value.importingDocumentId)
        assertEquals(UiText.of(R.string.library_import_indexing, 2, 5), vm.uiState.value.importProgressText)
        val (name, category, passed) = importer.imports.single()
        assertEquals("notes.md", name)
        assertEquals("user notes", category)
        assertSame(stream, passed)

        importer.hold!!.complete(Unit)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertNull(state.importingDocumentId)
        assertNull(state.importProgressText)
        assertEquals(UiText.of(R.string.library_document_ready, "notes.md"), state.userMessage)

        vm.clearUserMessage()
        assertNull(vm.uiState.value.userMessage)
    }

    @Test
    fun aFailedImportSaysWhy() = runTest(dispatcher) {
        importer.steps = listOf(IndexingProgress.Started("d2"), IndexingProgress.Failed("d2", "Unsupported file type: x.exe"))
        val vm = viewModel().also { advanceUntilIdle() }

        vm.importFile("x.exe", "user notes", ByteArrayInputStream(ByteArray(0)))
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.importingDocumentId)
        assertEquals(UiText.of(R.string.library_import_failed, "Unsupported file type: x.exe"), state.userMessage)
    }

    @Test
    fun reindexGoesThroughTheImporter() = runTest(dispatcher) {
        importer.steps = listOf(IndexingProgress.Started("a"), IndexingProgress.Completed("a", 3))
        val vm = viewModel().also { advanceUntilIdle() }

        vm.reindex("a")
        advanceUntilIdle()

        assertEquals(listOf("a"), importer.reindexed)
        assertEquals(UiText.of(R.string.library_document_ready, UiText.of(R.string.library_document_fallback_title)), vm.uiState.value.userMessage)
    }

    @Test
    fun openingADocumentShowsItsPassagesInOrder() = runTest(dispatcher) {
        knowledge.chunks["a"] = listOf(chunk("a", 2), chunk("a", 0), chunk("a", 1))
        val vm = viewModel().also { advanceUntilIdle() }

        vm.openDocument("a")
        advanceUntilIdle()
        assertEquals("a", vm.uiState.value.openedDocumentId)
        assertEquals(listOf(0, 1, 2), vm.uiState.value.openedDocumentChunks.map { it.index })

        vm.closeDocument()
        assertNull(vm.uiState.value.openedDocumentId)
        assertTrue(vm.uiState.value.openedDocumentChunks.isEmpty())
    }

    @Test
    fun deletingRemovesTheDocument() = runTest(dispatcher) {
        knowledge.documents.value = listOf(doc("a", 1), doc("b", 2))
        val vm = viewModel().also { advanceUntilIdle() }

        vm.deleteDocument("a")
        advanceUntilIdle()

        assertEquals(listOf("a"), knowledge.deleted)
        assertEquals(listOf("b"), vm.uiState.value.documents.map { it.id })
    }

    @Test
    fun searchAndFoldersChangeOnlyWhatIsShown() = runTest(dispatcher) {
        knowledge.documents.value = listOf(doc("a", 1))
        val vm = viewModel().also { advanceUntilIdle() }

        vm.openFolder("user notes")
        assertEquals(listOf("a"), vm.uiState.value.visibleDocuments.map { it.id })
        vm.closeFolder()
        assertTrue(vm.uiState.value.showFolders)
        vm.updateSearchQuery("A.MD")
        assertEquals(listOf("a"), vm.uiState.value.visibleDocuments.map { it.id })
    }
}
