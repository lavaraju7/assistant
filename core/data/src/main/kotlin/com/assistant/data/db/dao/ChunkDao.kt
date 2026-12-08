package com.assistant.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.assistant.data.db.entity.ChunkEntity

data class ChunkWithDocument(
    @Embedded val chunk: ChunkEntity,
    @ColumnInfo(name = "document_title") val documentTitle: String,
    @ColumnInfo(name = "document_status") val documentStatus: String
)

data class DocumentEmbeddingModel(
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "embedding_model_id") val embeddingModelId: String
)

@Dao
interface ChunkDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<ChunkEntity>)

    /** FTS4 external-content tables don't auto-sync (unlike FTS5); rebuild after every write. */
    @Query("INSERT INTO chunk_fts(chunk_fts) VALUES('rebuild')")
    suspend fun rebuildFtsIndex()

    @Transaction
    suspend fun insertChunksAndRebuildFts(chunks: List<ChunkEntity>) {
        insertChunks(chunks)
        rebuildFtsIndex()
    }

    @Transaction
    suspend fun deleteChunksForDocumentAndRebuildFts(documentId: String) {
        deleteChunksForDocument(documentId)
        rebuildFtsIndex()
    }

    @Query("SELECT * FROM chunk WHERE document_id = :documentId ORDER BY chunk_index")
    suspend fun getChunksForDocument(documentId: String): List<ChunkEntity>

    /** Every chunk with its document's title and status; retrieval filters in the domain (KI4). */
    @Query(
        """
        SELECT chunk.*, document.title AS document_title, document.status AS document_status
        FROM chunk INNER JOIN document ON document.id = chunk.document_id
        """
    )
    suspend fun getChunksWithDocument(): List<ChunkWithDocument>

    @Query("SELECT DISTINCT document_id, embedding_model_id FROM chunk")
    suspend fun getDocumentEmbeddingModels(): List<DocumentEmbeddingModel>

    @Query(
        """
        SELECT chunk.* FROM chunk
        INNER JOIN chunk_fts ON chunk.row_id = chunk_fts.rowid
        INNER JOIN document ON document.id = chunk.document_id
        WHERE chunk_fts MATCH :ftsQuery AND document.status = 'READY'
        LIMIT :limit
        """
    )
    /**
     * Keyword candidates from ready documents only, so unsearchable documents cannot take the
     * keyword slots (O4). FTS4 has no ranking function, so the caller over-fetches and ranks.
     */
    suspend fun searchFts(ftsQuery: String, limit: Int): List<ChunkEntity>

    @Query("DELETE FROM chunk WHERE document_id = :documentId")
    suspend fun deleteChunksForDocument(documentId: String)
}
