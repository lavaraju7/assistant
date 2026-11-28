package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chunk",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["document_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("document_id")]
)
data class ChunkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "row_id")
    val rowId: Long = 0,

    @ColumnInfo(name = "document_id")
    val documentId: String,

    @ColumnInfo(name = "chunk_index")
    val chunkIndex: Int,

    @ColumnInfo(name = "section_title")
    val sectionTitle: String?,

    @ColumnInfo(name = "page")
    val page: Int?,

    @ColumnInfo(name = "text")
    val text: String,

    @ColumnInfo(name = "embedding", typeAffinity = ColumnInfo.BLOB)
    val embedding: ByteArray,

    @ColumnInfo(name = "embedding_model_id")
    val embeddingModelId: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChunkEntity) return false
        return rowId == other.rowId && documentId == other.documentId && chunkIndex == other.chunkIndex &&
            sectionTitle == other.sectionTitle && page == other.page && text == other.text &&
            embedding.contentEquals(other.embedding) && embeddingModelId == other.embeddingModelId
    }

    override fun hashCode(): Int {
        var result = rowId.hashCode()
        result = 31 * result + documentId.hashCode()
        result = 31 * result + chunkIndex
        result = 31 * result + (sectionTitle?.hashCode() ?: 0)
        result = 31 * result + (page ?: 0)
        result = 31 * result + text.hashCode()
        result = 31 * result + embedding.contentHashCode()
        result = 31 * result + embeddingModelId.hashCode()
        return result
    }
}
