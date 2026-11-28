package com.assistant.data.db.entity

import androidx.room.Entity
import androidx.room.Fts4

/** Keyword index over [ChunkEntity.text] (ARCHITECTURE.md section 10): Room FTS4 external-content table. */
@Fts4(contentEntity = ChunkEntity::class)
@Entity(tableName = "chunk_fts")
data class ChunkFtsEntity(
    val text: String
)
