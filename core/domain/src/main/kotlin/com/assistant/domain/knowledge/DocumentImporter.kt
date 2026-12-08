package com.assistant.domain.knowledge

import kotlinx.coroutines.flow.Flow
import java.io.InputStream

/**
 * Brings a picked file into the knowledge library and re-runs indexing (ARCHITECTURE.md section 3,
 * decision 83). Implemented by `data.knowledge.ImportDocumentUseCase`; the library screen depends on
 * this so it can be tested without Android storage (PRAGMA_FINDINGS G3).
 */
interface DocumentImporter {
    /** Stores [inputStream] as a new document named [pickedName] in [category] and indexes it. Closes the stream. */
    fun import(pickedName: String, category: String, inputStream: InputStream): Flow<IndexingProgress>

    /** Re-reads a stored document and indexes it again, replacing its passages. */
    fun reindex(documentId: String): Flow<IndexingProgress>
}
