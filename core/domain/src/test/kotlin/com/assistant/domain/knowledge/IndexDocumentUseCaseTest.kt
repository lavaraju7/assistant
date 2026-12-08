package com.assistant.domain.knowledge

import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

class IndexDocumentUseCaseTest {

    private val embeddingModel = InstalledModel(
        id = "bge-small",
        role = ModelRole.EMBEDDING,
        runtime = "llama.cpp",
        displayName = "bge-small-en-v1.5",
        fileName = "bge-small.gguf",
        path = "/models/bge-small.gguf",
        sizeBytes = 35_000_000,
        sha256 = "abc",
        status = ModelStatus.INSTALLED,
        license = "MIT"
    )

    private class FakeEmbeddingEngine : EmbeddingEngine {
        val embedCalls = mutableListOf<String>()
        var failOn: String? = null
        override val dimensions: Int = 4
        override suspend fun load(model: InstalledModel): LoadResult = LoadResult.Success(model.id)
        override suspend fun embed(texts: List<String>): List<FloatArray> {
            embedCalls.addAll(texts)
            return texts.map { text ->
                if (text == failOn) throw IllegalStateException("embedding failed for test")
                floatArrayOf(text.length.toFloat(), 0f, 0f, 0f)
            }
        }
        override suspend fun unload() {}
    }

    private class FakeModelRepository(private val models: List<InstalledModel>) : ModelRepository {
        override fun getInstalledModels(): Flow<List<InstalledModel>> = flowOf(models)
        override suspend fun getInstalledModel(id: String): InstalledModel? = models.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> = models.filter { it.role == role }
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(
            fileName: String,
            inputStream: InputStream,
            expectedSha256: String?,
            onProgress: (bytesCopied: Long) -> Unit
        ): DomainResult<InstalledModel> = DomainResult.Failure("not supported in fake")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> =
            DomainResult.Failure("not supported in fake")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }

    private class FakeKnowledgeRepository : KnowledgeRepository {
        val documents = mutableMapOf<String, KnowledgeDocument>()
        val chunksByDocument = mutableMapOf<String, MutableList<EmbeddedChunk>>()
        val statusUpdates = mutableListOf<Pair<String, DocumentStatus>>()
        val analyses = mutableMapOf<String, Pair<DocumentMetadata, DocumentQuality>>()

        override fun observeDocuments(): Flow<List<KnowledgeDocument>> = flowOf(documents.values.toList())
        override suspend fun getDocument(id: String): KnowledgeDocument? = documents[id]
        override suspend fun saveDocument(document: KnowledgeDocument) {
            documents[document.id] = document
        }
        override suspend fun updateStatus(id: String, status: DocumentStatus, failureReason: String?) {
            statusUpdates.add(id to status)
            documents[id]?.let { documents[id] = it.copy(status = status, failureReason = failureReason) }
        }
        override suspend fun saveAnalysis(id: String, metadata: DocumentMetadata, quality: DocumentQuality) {
            analyses[id] = metadata to quality
        }
        override suspend fun getChunks(documentId: String): List<EmbeddedChunk> = chunksByDocument[documentId] ?: emptyList()
        override suspend fun getRetrievalCandidates() = (chunksByDocument.values.flatten()).map { com.assistant.domain.knowledge.RetrievalCandidate(it, "Doc", com.assistant.domain.knowledge.DocumentStatus.READY) }
        override suspend fun getChunkEmbeddingModelIds() = emptyMap<String, Set<String>>()
        override suspend fun saveChunks(chunks: List<EmbeddedChunk>) {
            for (chunk in chunks) {
                chunksByDocument.getOrPut(chunk.chunk.documentId) { mutableListOf() }.add(chunk)
            }
        }
        override suspend fun clearChunks(documentId: String) {
            chunksByDocument.remove(documentId)
        }
        override suspend fun deleteDocument(id: String) {
            documents.remove(id)
            chunksByDocument.remove(id)
        }
    }

    private fun txtParser() = TextDocumentParser(DocumentFormat.TXT)

    @Test
    fun testSuccessfulIndexingEmbedsEveryChunkAndMarksReady() = runTest {
        val knowledgeRepository = FakeKnowledgeRepository()
        knowledgeRepository.documents["doc-1"] = KnowledgeDocument(
            id = "doc-1", title = "t", category = "general", format = DocumentFormat.TXT,
            path = "/x", status = DocumentStatus.PENDING, createdAtMs = 0
        )
        val embeddingEngine = FakeEmbeddingEngine()
        val useCase = IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = embeddingEngine,
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            chunker = DocumentChunker(targetTokens = 1000, overlapTokens = 10)
        )

        val events = useCase.execute("doc-1", txtParser(), "hello world".toByteArray()).toList()

        assertTrue(events.first() is IndexingProgress.Started)
        assertTrue(events.last() is IndexingProgress.Completed)
        assertEquals(DocumentStatus.READY, knowledgeRepository.documents["doc-1"]?.status)
        assertEquals(1, knowledgeRepository.getChunks("doc-1").size)
        assertEquals("bge-small", knowledgeRepository.getChunks("doc-1")[0].embeddingModelId)
    }

    @Test
    fun indexingStoresTheParsedMetadataAndMeasuredQuality() = runTest {
        val knowledgeRepository = FakeKnowledgeRepository()
        knowledgeRepository.documents["doc-1"] = KnowledgeDocument(
            id = "doc-1", title = "notes.md", category = "general", format = DocumentFormat.MARKDOWN,
            path = "/x", status = DocumentStatus.PENDING, createdAtMs = 0
        )
        val useCase = IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = FakeEmbeddingEngine(),
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            chunker = DocumentChunker(targetTokens = 1000, overlapTokens = 10)
        )
        val bytes = "# Caching guide\nCaches keep hot data close.\n## Eviction\nLRU drops the oldest entry.".toByteArray()

        useCase.execute("doc-1", TextDocumentParser(DocumentFormat.MARKDOWN), bytes).toList()

        val (metadata, quality) = knowledgeRepository.analyses.getValue("doc-1")
        assertEquals("Caching guide", metadata.title)
        assertEquals(bytes.size.toLong(), quality.fileBytes)
        assertEquals(2, quality.headingCount)
        assertEquals(knowledgeRepository.getChunks("doc-1").size, quality.chunkCount)
    }

    @Test
    fun testResumesFromAlreadyEmbeddedChunksOnly() = runTest {
        val knowledgeRepository = FakeKnowledgeRepository()
        knowledgeRepository.documents["doc-1"] = KnowledgeDocument(
            id = "doc-1", title = "t", category = "general", format = DocumentFormat.TXT,
            path = "/x", status = DocumentStatus.INDEXING, createdAtMs = 0
        )
        // Simulate chunk 0 already embedded by a prior, interrupted run.
        val text = (1..400).joinToString(" ") { "word$it" }
        val chunker = DocumentChunker(targetTokens = 50, overlapTokens = 5)
        val allChunks = chunker.chunk("doc-1", ParsedDocument(listOf(ParsedSection(null, text))))
        assertTrue("expected more than one chunk for this test", allChunks.size > 1)
        knowledgeRepository.saveChunks(listOf(EmbeddedChunk(allChunks[0], floatArrayOf(1f), "bge-small")))

        val embeddingEngine = FakeEmbeddingEngine()
        val useCase = IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = embeddingEngine,
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            chunker = chunker
        )

        useCase.execute("doc-1", txtParser(), text.toByteArray()).toList()

        // Chunk 0's text must never have been re-embedded.
        assertTrue(allChunks[0].text !in embeddingEngine.embedCalls)
        assertEquals(allChunks.size, knowledgeRepository.getChunks("doc-1").size)
        assertEquals(DocumentStatus.READY, knowledgeRepository.documents["doc-1"]?.status)
    }

    @Test
    fun testMalformedInputFailsWithParserReason() = runTest {
        val knowledgeRepository = FakeKnowledgeRepository()
        knowledgeRepository.documents["doc-1"] = KnowledgeDocument(
            id = "doc-1", title = "t", category = "general", format = DocumentFormat.JSON,
            path = "/x", status = DocumentStatus.PENDING, createdAtMs = 0
        )
        val useCase = IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = FakeEmbeddingEngine(),
            modelRepository = FakeModelRepository(listOf(embeddingModel))
        )

        val events = useCase.execute("doc-1", JsonDocumentParser(), "{not json".toByteArray()).toList()

        assertTrue(events.last() is IndexingProgress.Failed)
        assertEquals(DocumentStatus.FAILED, knowledgeRepository.documents["doc-1"]?.status)
        assertTrue(knowledgeRepository.getChunks("doc-1").isEmpty())
    }

    @Test
    fun testNoEmbeddingModelInstalledFails() = runTest {
        val knowledgeRepository = FakeKnowledgeRepository()
        knowledgeRepository.documents["doc-1"] = KnowledgeDocument(
            id = "doc-1", title = "t", category = "general", format = DocumentFormat.TXT,
            path = "/x", status = DocumentStatus.PENDING, createdAtMs = 0
        )
        val useCase = IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = FakeEmbeddingEngine(),
            modelRepository = FakeModelRepository(emptyList())
        )

        val events = useCase.execute("doc-1", txtParser(), "hello world".toByteArray()).toList()

        assertTrue(events.last() is IndexingProgress.Failed)
        assertEquals(DocumentStatus.FAILED, knowledgeRepository.documents["doc-1"]?.status)
    }

    @Test
    fun testEmbeddingFailureMarksDocumentFailedWithoutLosingAlreadySavedChunks() = runTest {
        val knowledgeRepository = FakeKnowledgeRepository()
        knowledgeRepository.documents["doc-1"] = KnowledgeDocument(
            id = "doc-1", title = "t", category = "general", format = DocumentFormat.TXT,
            path = "/x", status = DocumentStatus.PENDING, createdAtMs = 0
        )
        val text = (1..2000).joinToString(" ") { "word$it" }
        val chunker = DocumentChunker(targetTokens = 50, overlapTokens = 5)
        val allChunks = chunker.chunk("doc-1", ParsedDocument(listOf(ParsedSection(null, text))))
        val batch = IndexDocumentUseCase.SAVE_BATCH_SIZE
        assertTrue(allChunks.size > batch)

        // Fails on the first passage of the second batch.
        val embeddingEngine = FakeEmbeddingEngine().apply { failOn = allChunks[batch].text }
        val useCase = IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = embeddingEngine,
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            chunker = chunker
        )

        val events = useCase.execute("doc-1", txtParser(), text.toByteArray()).toList()

        assertTrue(events.last() is IndexingProgress.Failed)
        assertEquals(DocumentStatus.FAILED, knowledgeRepository.documents["doc-1"]?.status)
        // The first batch was embedded and saved before the second failed; it must survive for resume.
        assertEquals(batch, knowledgeRepository.getChunks("doc-1").size)
    }
}
