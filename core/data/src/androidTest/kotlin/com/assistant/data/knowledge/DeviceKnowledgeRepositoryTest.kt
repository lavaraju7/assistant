package com.assistant.data.knowledge

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.EmbeddedChunk
import com.assistant.domain.knowledge.KnowledgeDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M7 Task 6 device check: the `document`/`chunk`/`chunk_fts` tables (migration 3->4), the
 * embedding BLOB round-trip, and FTS4 keyword search end to end on a real encrypted database.
 */
@RunWith(AndroidJUnit4::class)
class DeviceKnowledgeRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: KnowledgeRepositoryImpl
    private lateinit var keywordSearch: KeywordSearchImpl
    private val dbName = "test_knowledge_assistant.db"

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)

        val factory = SupportOpenHelperFactory("test-passphrase".toByteArray())
        database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()

        repository = KnowledgeRepositoryImpl(database.documentDao(), database.chunkDao(), database)
        keywordSearch = KeywordSearchImpl(database.chunkDao())
    }

    @After
    fun tearDown() {
        if (::database.isInitialized && database.isOpen) database.close()
        context.deleteDatabase(dbName)
    }

    private fun sampleDocument(id: String = "doc-1") = KnowledgeDocument(
        id = id, title = "Binary Search Notes", category = "technical knowledge",
        format = DocumentFormat.TXT, path = "/tmp/$id.txt", status = DocumentStatus.PENDING,
        createdAtMs = System.currentTimeMillis()
    )

    @Test
    fun testSaveAndRetrieveDocumentAndChunksWithEmbeddingRoundTrip() = runBlocking {
        repository.saveDocument(sampleDocument())
        val embedding = floatArrayOf(0.1f, -0.2f, 0.3f, 0.4f)
        val chunk = DocumentChunk("doc-1", 0, "Intro", null, "Binary search runs in logarithmic time.")
        repository.saveChunks(listOf(EmbeddedChunk(chunk, embedding, "bge-small")))

        val stored = repository.getChunks("doc-1")
        assertEquals(1, stored.size)
        assertEquals(chunk.text, stored[0].chunk.text)
        assertEquals(embedding.toList(), stored[0].embedding.toList())
        assertEquals("bge-small", stored[0].embeddingModelId)

        val doc = repository.getDocument("doc-1")
        assertEquals(DocumentStatus.PENDING, doc?.status)
    }

    @Test
    fun testKeywordSearchFindsChunkByMatchingWord() = runBlocking {
        repository.saveDocument(sampleDocument())
        repository.saveChunks(
            listOf(
                EmbeddedChunk(DocumentChunk("doc-1", 0, null, null, "Binary search runs in logarithmic time."), floatArrayOf(1f), "m"),
                EmbeddedChunk(DocumentChunk("doc-1", 1, null, null, "Load balancers distribute traffic across servers."), floatArrayOf(1f), "m")
            )
        )
        // Only ready documents are searched.
        assertTrue(keywordSearch.search("logarithmic search", limit = 10).isEmpty())
        repository.updateStatus("doc-1", DocumentStatus.READY, null)

        val results = keywordSearch.search("logarithmic search", limit = 10)

        assertTrue(results.isNotEmpty())
        assertTrue(results.any { it.chunk.text.contains("logarithmic") })
    }

    @Test
    fun testUpdateStatusPersistsFailureReason() = runBlocking {
        repository.saveDocument(sampleDocument())
        repository.updateStatus("doc-1", DocumentStatus.FAILED, "Malformed JSON")

        val doc = repository.getDocument("doc-1")
        assertEquals(DocumentStatus.FAILED, doc?.status)
        assertEquals("Malformed JSON", doc?.failureReason)
    }

    @Test
    fun testClearChunksRemovesChunksButKeepsDocument() = runBlocking {
        repository.saveDocument(sampleDocument())
        repository.saveChunks(listOf(EmbeddedChunk(DocumentChunk("doc-1", 0, null, null, "text"), floatArrayOf(1f), "m")))

        repository.clearChunks("doc-1")

        assertTrue(repository.getChunks("doc-1").isEmpty())
        assertEquals(DocumentStatus.PENDING, repository.getDocument("doc-1")?.status)
    }

    @Test
    fun testDeleteDocumentCascadesChunksAndRemovesRow() = runBlocking {
        repository.saveDocument(sampleDocument())
        repository.saveChunks(listOf(EmbeddedChunk(DocumentChunk("doc-1", 0, null, null, "text"), floatArrayOf(1f), "m")))

        repository.deleteDocument("doc-1")

        assertNull(repository.getDocument("doc-1"))
        assertTrue(repository.getChunks("doc-1").isEmpty())
        assertTrue(repository.observeDocuments().first().isEmpty())
    }

    @Test
    fun testRetrievalCandidatesSpanMultipleDocuments() = runBlocking {
        repository.saveDocument(sampleDocument("doc-1"))
        repository.saveDocument(sampleDocument("doc-2"))
        repository.saveChunks(
            listOf(
                EmbeddedChunk(DocumentChunk("doc-1", 0, null, null, "a"), floatArrayOf(1f), "m"),
                EmbeddedChunk(DocumentChunk("doc-2", 0, null, null, "b"), floatArrayOf(1f), "m")
            )
        )

        val all = repository.getRetrievalCandidates()

        assertEquals(2, all.size)
        assertEquals(setOf("doc-1", "doc-2"), all.map { it.embedded.chunk.documentId }.toSet())
        assertEquals(mapOf("doc-1" to setOf("m"), "doc-2" to setOf("m")), repository.getChunkEmbeddingModelIds())
    }
}
