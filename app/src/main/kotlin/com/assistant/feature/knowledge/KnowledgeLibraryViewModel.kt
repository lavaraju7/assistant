package com.assistant.feature.knowledge

import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.knowledge.DocumentImporter
import kotlinx.coroutines.flow.combine
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.knowledge.RetrievalEligibility
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    "technical knowledge", "storytelling", "communication techniques",
    "evaluation rubrics", "coaching methodologies", "user notes"
)

/** A library folder (M11 Task 9, SPEC.md S6, decision 34): one per existing category. */
data class LibraryFolder(val category: String, val documentCount: Int)

/** Folder for documents whose category is outside [KNOWLEDGE_CATEGORIES] (older imports), so none are hidden. */
const val OTHER_FOLDER = "other"

data class KnowledgeLibraryUiState(
    val documents: List<KnowledgeDocument> = emptyList(),
    val searchQuery: String = "",
    /** The folder being viewed, or null for the folder list. */
    val openedFolder: String? = null,
    val importingDocumentId: String? = null,
    val importProgressText: UiText? = null,
    val openedDocumentId: String? = null,
    val openedDocumentChunks: List<DocumentChunk> = emptyList(),
    /** Ready documents embedded with another embedding model; retrieval skips them (KI4). */
    val reindexNeededIds: Set<String> = emptySet(),
    val userMessage: UiText? = null,
    /** True once the stored documents have been read, so an empty list is not mistaken for "none yet". */
    val isLoaded: Boolean = false
) {
    /** The first-use screen: nothing imported yet and no search under way (DESIGN-SPEC.md 6.6). */
    val showFirstUse: Boolean get() = isLoaded && documents.isEmpty() && searchQuery.isBlank()

    /** Search always covers every document; otherwise the opened folder's documents, or none (folders shown). */
    val visibleDocuments: List<KnowledgeDocument>
        get() = when {
            searchQuery.isNotBlank() -> documents.filter {
                it.title.contains(searchQuery, ignoreCase = true) || it.category.contains(searchQuery, ignoreCase = true)
            }
            openedFolder != null -> documents.filter { folderOf(it) == openedFolder }
            else -> emptyList()
        }

    val showFolders: Boolean get() = searchQuery.isBlank() && openedFolder == null

    /** Every category folder in F8.14 order with its count, then "other" only when it has documents. */
    val folders: List<LibraryFolder>
        get() {
            val counts = documents.groupingBy { folderOf(it) }.eachCount()
            val known = KNOWLEDGE_CATEGORIES.map { LibraryFolder(it, counts[it] ?: 0) }
            val other = counts[OTHER_FOLDER]?.let { listOf(LibraryFolder(OTHER_FOLDER, it)) }.orEmpty()
            return known + other
        }

    companion object {
        fun folderOf(document: KnowledgeDocument): String =
            KNOWLEDGE_CATEGORIES.firstOrNull { it.equals(document.category.trim(), ignoreCase = true) } ?: OTHER_FOLDER
    }
}

@HiltViewModel
class KnowledgeLibraryViewModel @Inject constructor(
    private val knowledgeRepository: KnowledgeRepository,
    private val documentImporter: DocumentImporter,
    private val modelRepository: ModelRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(KnowledgeLibraryUiState())
    val uiState: StateFlow<KnowledgeLibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(knowledgeRepository.observeDocuments(), modelRepository.getInstalledModels()) { docs, _ -> docs }
                .collectLatest { docs ->
                    _uiState.update { it.copy(documents = docs.sortedByDescending { d -> d.createdAtMs }, isLoaded = true) }
                    val reindexNeeded = reindexNeededIds(docs)
                    _uiState.update { it.copy(reindexNeededIds = reindexNeeded) }
                }
        }
    }

    /** Same embedding-model choice as retrieval ([com.assistant.domain.retrieval.RetrieveEvidenceUseCase]). */
    private suspend fun reindexNeededIds(docs: List<KnowledgeDocument>): Set<String> {
        val installedId = modelRepository.getInstalledModelsByRole(ModelRole.EMBEDDING).firstOrNull()?.id
        val modelIdsByDocument = knowledgeRepository.getChunkEmbeddingModelIds()
        return docs.filter {
            RetrievalEligibility.needsReindex(it.status, modelIdsByDocument[it.id].orEmpty(), installedId)
        }.mapTo(mutableSetOf()) { it.id }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun openFolder(category: String) {
        _uiState.update { it.copy(openedFolder = category) }
    }

    fun closeFolder() {
        _uiState.update { it.copy(openedFolder = null) }
    }

    fun importFile(fileName: String, category: String, inputStream: InputStream) {
        viewModelScope.launch {
            documentImporter.import(fileName, category, inputStream).collect { progress ->
                applyProgress(progress, fallbackTitle = fileName)
            }
        }
    }

    fun reindex(documentId: String) {
        viewModelScope.launch {
            documentImporter.reindex(documentId).collect { progress -> applyProgress(progress) }
        }
    }

    private fun applyProgress(progress: IndexingProgress, fallbackTitle: String? = null) {
        when (progress) {
            is IndexingProgress.Started -> _uiState.update {
                it.copy(importingDocumentId = progress.documentId, importProgressText = UiText.of(R.string.library_import_starting))
            }
            is IndexingProgress.Embedding -> _uiState.update {
                it.copy(importProgressText = UiText.of(R.string.library_import_indexing, progress.completed, progress.total))
            }
            is IndexingProgress.Completed -> _uiState.update {
                it.copy(importingDocumentId = null, importProgressText = null, userMessage = UiText.of(R.string.library_document_ready, fallbackTitle ?: UiText.of(R.string.library_document_fallback_title)))
            }
            is IndexingProgress.Failed -> _uiState.update {
                it.copy(importingDocumentId = null, importProgressText = null, userMessage = UiText.of(R.string.library_import_failed, progress.reason))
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
