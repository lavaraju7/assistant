package com.assistant.domain.knowledge

/** One retrieval unit, attributed back to its document and location (F8.10, F8.11). */
data class DocumentChunk(
    val documentId: String,
    val index: Int,
    val sectionTitle: String?,
    val page: Int?,
    val text: String
)
