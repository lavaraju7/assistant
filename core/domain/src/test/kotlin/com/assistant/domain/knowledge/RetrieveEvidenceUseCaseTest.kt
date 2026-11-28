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
import com.assistant.domain.retrieval.KeywordSearch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

class RetrieveEvidenceUseCaseTest {

    private val embeddingModel = InstalledModel(
        id = "bge-small", role = ModelRole.EMBEDDING, runtime = "llama.cpp", displayName = "bge-small",
        fileName = "bge-small.gguf", path = "/models/bge-small.gguf", sizeBytes = 1, sha256 = "x",
        status = ModelStatus.INSTALLED, license = "MIT"
    )

    private class FakeEmbeddingEngine(private val vectorForQuery: FloatArray) : EmbeddingEngine {
        override val dimensions: Int = vectorForQuery.size
        override suspend fun load(model: InstalledModel): LoadResult = LoadResult.Success(model.id)
        override suspend fun embed(texts: List<String>): List<FloatArray> = texts.map { vectorForQuery }
        override suspend fun unload() {}
    }

    private class FakeModelRepository(private val models: List<InstalledModel>) : ModelRepository {
        override fun getInstalledModels(): Flow<List<InstalledModel>> = flowOf(models)
        override suspend fun getInstalledModel(id: String): InstalledModel? = models.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> = models.filter { it.role == role }
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit) =
            DomainResult.Failure("not supported in fake")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File) =
            DomainResult.Failure("not supported in fake")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }

    private class FakeKnowledgeRepository(private val allChunks: List<EmbeddedChunk>) : KnowledgeRepository {
        override fun observeDocuments(): Flow<List<KnowledgeDocument>> = flowOf(emptyList())
        override suspend fun getDocument(id: String): KnowledgeDocument? = null
        override suspend fun saveDocument(document: KnowledgeDocument) {}
        override suspend fun updateStatus(id: String, status: DocumentStatus, failureReason: String?) {}
        override suspend fun getChunks(documentId: String): List<EmbeddedChunk> = allChunks.filter { it.chunk.documentId == documentId }
        override suspend fun getAllChunks(): List<EmbeddedChunk> = allChunks
        override suspend fun saveChunks(chunks: List<EmbeddedChunk>) {}
        override suspend fun clearChunks(documentId: String) {}
        override suspend fun deleteDocument(id: String) {}
    }

    private fun chunk(index: Int, text: String) = DocumentChunk("doc-1", index, "Section $index", null, text)

    @Test
    fun testReturnsNumberedEvidenceWhenAboveThreshold() = runTest {
        val matching = EmbeddedChunk(chunk(0, "cache invalidation strategies"), floatArrayOf(1f, 0f), "bge-small")
        val useCase = RetrieveEvidenceUseCase(
            knowledgeRepository = FakeKnowledgeRepository(listOf(matching)),
            embeddingEngine = FakeEmbeddingEngine(floatArrayOf(1f, 0f)),
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            similarityThreshold = 0.5f
        )

        val result = useCase.execute("how does cache invalidation work?")

        assertEquals(1, result.evidenceChunks.size)
        assertEquals(1, result.evidenceChunks[0].sourceIndex)
        assertEquals("cache invalidation strategies", result.evidenceChunks[0].text)
        assertEquals(matching.chunk, result.chunksBySourceIndex[1])
    }

    @Test
    fun testBelowThresholdReturnsNoEvidence() = runTest {
        val unrelated = EmbeddedChunk(chunk(0, "unrelated text"), floatArrayOf(0f, 1f), "bge-small")
        val useCase = RetrieveEvidenceUseCase(
            knowledgeRepository = FakeKnowledgeRepository(listOf(unrelated)),
            embeddingEngine = FakeEmbeddingEngine(floatArrayOf(1f, 0f)), // orthogonal to the chunk's embedding
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            similarityThreshold = 0.5f
        )

        val result = useCase.execute("some unrelated query")

        assertTrue(result.evidenceChunks.isEmpty())
        assertTrue(result.chunksBySourceIndex.isEmpty())
    }

    @Test
    fun testNoEmbeddingModelReturnsNoEvidence() = runTest {
        val useCase = RetrieveEvidenceUseCase(
            knowledgeRepository = FakeKnowledgeRepository(listOf(EmbeddedChunk(chunk(0, "x"), floatArrayOf(1f), "bge-small"))),
            embeddingEngine = FakeEmbeddingEngine(floatArrayOf(1f)),
            modelRepository = FakeModelRepository(emptyList())
        )

        val result = useCase.execute("query")

        assertTrue(result.evidenceChunks.isEmpty())
    }

    @Test
    fun testEmptyLibraryReturnsNoEvidence() = runTest {
        val useCase = RetrieveEvidenceUseCase(
            knowledgeRepository = FakeKnowledgeRepository(emptyList()),
            embeddingEngine = FakeEmbeddingEngine(floatArrayOf(1f)),
            modelRepository = FakeModelRepository(listOf(embeddingModel))
        )

        val result = useCase.execute("query")

        assertTrue(result.evidenceChunks.isEmpty())
    }

    @Test
    fun testKeywordHitAloneCanSurfaceAChunkThatMissedTheSemanticTopList() = runTest {
        val keywordHit = chunk(1, "the keyword-relevant chunk")
        val useCase = RetrieveEvidenceUseCase(
            knowledgeRepository = FakeKnowledgeRepository(
                listOf(EmbeddedChunk(chunk(0, "semantic match"), floatArrayOf(1f, 0f), "bge-small"))
            ),
            embeddingEngine = FakeEmbeddingEngine(floatArrayOf(1f, 0f)),
            modelRepository = FakeModelRepository(listOf(embeddingModel)),
            keywordSearch = KeywordSearch { _, _ -> listOf(com.assistant.domain.retrieval.ScoredChunk(keywordHit, 1f)) },
            similarityThreshold = 0.5f
        )

        val result = useCase.execute("query")

        assertEquals(2, result.evidenceChunks.size)
        assertTrue(result.chunksBySourceIndex.values.any { it.index == 1 })
    }
}
