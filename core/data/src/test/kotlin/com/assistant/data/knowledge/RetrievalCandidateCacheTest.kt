package com.assistant.data.knowledge

import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.EmbeddedChunk
import com.assistant.domain.knowledge.RetrievalCandidate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RetrievalCandidateCacheTest {

    private fun candidate(text: String) = RetrievalCandidate(
        embedded = EmbeddedChunk(
            chunk = DocumentChunk(documentId = "doc", index = 0, sectionTitle = null, page = null, text = text),
            embedding = floatArrayOf(1f),
            embeddingModelId = "embed"
        ),
        documentTitle = "Doc",
        documentStatus = DocumentStatus.READY
    )

    @Test
    fun `second read is served from the cache`() = runTest {
        var loads = 0
        val cache = RetrievalCandidateCache { loads++; listOf(candidate("a")) }

        cache.get()
        cache.get()

        assertEquals(1, loads)
    }

    @Test
    fun `invalidate makes the next read load fresh data`() = runTest {
        var text = "old"
        val cache = RetrievalCandidateCache { listOf(candidate(text)) }
        cache.get()

        text = "new"
        cache.invalidate()

        assertEquals("new", cache.get().single().embedded.chunk.text)
    }

    @Test
    fun `a load that overlaps an invalidation is not kept`() = runTest {
        var loads = 0
        val loadStarted = CompletableDeferred<Unit>()
        val finishLoad = CompletableDeferred<Unit>()
        val cache = RetrievalCandidateCache {
            loads++
            if (loads == 1) {
                loadStarted.complete(Unit)
                finishLoad.await()
            }
            listOf(candidate("load $loads"))
        }

        val first = async { cache.get() }
        loadStarted.await()
        cache.invalidate() // a write lands while the first load is still reading
        finishLoad.complete(Unit)
        assertEquals("load 1", first.await().single().embedded.chunk.text)

        assertEquals("load 2", cache.get().single().embedded.chunk.text)
        assertEquals(2, loads)
    }
}
