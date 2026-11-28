package com.assistant.feature.knowledge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.data.knowledge.ImportDocumentUseCase
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.IndexingProgress
import com.assistant.domain.knowledge.KnowledgeDocument
import com.assistant.domain.knowledge.KnowledgeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import javax.inject.Inject

/** F8.14: the library's closed category vocabulary. */
val KNOWLEDGE_CATEGORIES = listOf(
    "technical knowledge", "interview preparation", "communication techniques",
    "evaluation rubrics", "coaching methodologies", "user notes"
)

data class KnowledgeLibraryUiState(
    val documents: List<KnowledgeDocument> = emptyList(),
    val searchQuery: String = "",
    val importingDocumentId: String? = null,
    val importProgressText: String? = null,
    val openedDocumentId: String? = null,
    val openedDocumentChunks: List<DocumentChunk> = emptyList(),
    val userMessage: String? = null
) {
    val visibleDocuments: List<KnowledgeDocument>
        get() = if (searchQuery.isBlank()) {
            documents
        } else {
            documents.filter {
                it.title.contains(searchQuery, ignoreCase = true) || it.category.contains(searchQuery, ignoreCase = true)
            }
        }
}

@HiltViewModel
class KnowledgeLibraryViewModel @Inject constructor(
    private val knowledgeRepository: KnowledgeRepository,
    private val importDocumentUseCase: ImportDocumentUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(KnowledgeLibraryUiState())
    val uiState: StateFlow<KnowledgeLibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            knowledgeRepository.observeDocuments().collectLatest { docs ->
                _uiState.update { it.copy(documents = docs.sortedByDescending { d -> d.createdAtMs }) }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun importFile(fileName: String, category: String, inputStream: InputStream) {
        viewModelScope.launch {
            importDocumentUseCase.import(fileName, category, inputStream).collect { progress ->
                applyProgress(progress, fallbackTitle = fileName)
            }
        }
    }

    fun reindex(documentId: String) {
        viewModelScope.launch {
            importDocumentUseCase.reindex(documentId).collect { progress -> applyProgress(progress) }
        }
    }

    private fun applyProgress(progress: IndexingProgress, fallbackTitle: String? = null) {
        when (progress) {
            is IndexingProgress.Started -> _uiState.update {
                it.copy(importingDocumentId = progress.documentId, importProgressText = "Starting…")
            }
            is IndexingProgress.Embedding -> _uiState.update {
                it.copy(importProgressText = "Indexing ${progress.completed}/${progress.total}")
            }
            is IndexingProgress.Completed -> _uiState.update {
                it.copy(importingDocumentId = null, importProgressText = null, userMessage = "${fallbackTitle ?: "Document"} is ready")
            }
            is IndexingProgress.Failed -> _uiState.update {
                it.copy(importingDocumentId = null, importProgressText = null, userMessage = "Import failed: ${progress.reason}")
            }
        }
    }

    fun openDocument(documentId: String) {
        viewModelScope.launch {
            val chunks = knowledgeRepository.getChunks(documentId).map { it.chunk }.sortedBy { it.index }
            _uiState.update { it.copy(openedDocumentId = documentId, openedDocumentChunks = chunks) }
        }
    }

    fun closeDocument() {
        _uiState.update { it.copy(openedDocumentId = null, openedDocumentChunks = emptyList()) }
    }

    fun deleteDocument(documentId: String) {
        viewModelScope.launch {
            knowledgeRepository.deleteDocument(documentId)
        }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }
}
