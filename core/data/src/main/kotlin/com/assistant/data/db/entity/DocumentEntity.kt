package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "document")
data class DocumentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "format")
    val format: String,

    @ColumnInfo(name = "path")
    val path: String,

    @ColumnInfo(name = "status")
    val status: String,

    @ColumnInfo(name = "failure_reason")
    val failureReason: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    /** `DocumentMetadata` as JSON (P2.6 Task 3, schema 7). */
    @ColumnInfo(name = "metadata_json")
    val metadataJson: String? = null,

    /** `DocumentQuality` as JSON, carrying its own `qualityVersion` (P2.6 Task 3, schema 7). */
    @ColumnInfo(name = "quality_json")
    val qualityJson: String? = null
)
