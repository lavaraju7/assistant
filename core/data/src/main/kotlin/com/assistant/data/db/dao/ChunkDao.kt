package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.assistant.data.db.entity.ChunkEntity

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

    @Query("SELECT * FROM chunk")
    suspend fun getAllChunks(): List<ChunkEntity>

    @Query(
        """
        SELECT chunk.* FROM chunk
        INNER JOIN chunk_fts ON chunk.row_id = chunk_fts.rowid
        WHERE chunk_fts MATCH :ftsQuery
        LIMIT :limit
        """
    )
    suspend fun searchFts(ftsQuery: String, limit: Int): List<ChunkEntity>

    @Query("DELETE FROM chunk WHERE document_id = :documentId")
    suspend fun deleteChunksForDocument(documentId: String)
}
