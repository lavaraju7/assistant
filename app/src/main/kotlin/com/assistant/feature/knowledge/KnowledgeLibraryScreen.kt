package com.assistant.feature.knowledge

import com.assistant.ui.components.FlatCard
import com.assistant.ui.components.EmptyStatePanel
import com.assistant.ui.asString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.assistant.domain.speech.DictationFit
import com.assistant.ui.components.DictationMic
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.assistant.R
import androidx.compose.ui.unit.dp
import com.assistant.domain.knowledge.DocumentStatus
import com.assistant.domain.knowledge.KnowledgeDocument
import kotlinx.coroutines.launch
import com.assistant.ui.components.readableContentWidth

private fun queryFileName(context: Context, uri: Uri): String {
    var name = "document"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex != -1 && cursor.moveToFirst()) {
            name = cursor.getString(nameIndex)
        }
    }
    return name
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeLibraryScreen(
    viewModel: KnowledgeLibraryViewModel,
    modifier: Modifier = Modifier,
    onOpenPacks: () -> Unit = {},
    onPractise: (topic: String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var pendingFile by remember { mutableStateOf<Pair<String, Uri>?>(null) }
    var deleteCandidate by remember { mutableStateOf<KnowledgeDocument?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingFile = queryFileName(context, uri) to uri
        }
    }

    val userMessage = uiState.userMessage?.asString()
    LaunchedEffect(userMessage) {
        userMessage?.let { msg ->
            coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
            viewModel.clearUserMessage()
        }
    }

    pendingFile?.let { (fileName, uri) ->
        CategoryPickerDialog(
            fileName = fileName,
            onDismiss = { pendingFile = null },
            onConfirm = { category ->
                val inputStream = context.contentResolver.openInputStream(uri)
                if (inputStream != null) {
                    viewModel.importFile(fileName, category, inputStream)
                }
                pendingFile = null
            }
        )
    }

    deleteCandidate?.let { document ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.library_delete, document.title)) },
            text = { Text(stringResource(R.string.library_this_removes_the_document_and)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteDocument(document.id)
                    deleteCandidate = null
                }) { Text(stringResource(R.string.btn_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    if (uiState.openedDocumentId != null) {
        PassageViewerDialog(
            chunks = uiState.openedDocumentChunks,
            documentTitle = uiState.documents.firstOrNull { it.id == uiState.openedDocumentId }?.title.orEmpty(),
            onPractise = onPractise,
            onDismiss = { viewModel.closeDocument() }
        )
    }

    Scaffold(
        topBar = {
            com.assistant.ui.components.ScreenTopBar(
                // A bottom-bar tab: no back arrow (found on device, M11 Task 11).
                title = androidx.compose.ui.res.stringResource(com.assistant.R.string.library_title),
            )
        },
        floatingActionButton = {
            // The empty state has its own Import button, so the floating one waits for a first document.
            if (uiState.documents.isNotEmpty()) {
                FloatingActionButton(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.FileOpen, contentDescription = stringResource(R.string.library_import_a_document))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).readableContentWidth().padding(16.dp)) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                label = { Text(stringResource(R.string.library_search_by_title_or_category)) },
                trailingIcon = {
                    DictationMic("library_search", uiState.searchQuery, viewModel::updateSearchQuery, fit = DictationFit.LINE)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Folders (M11 Task 9, SPEC.md S6): the existing categories, with counts. Search covers everything.
            androidx.activity.compose.BackHandler(enabled = uiState.openedFolder != null && uiState.searchQuery.isBlank()) {
                viewModel.closeFolder()
            }
            if (uiState.showFolders) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (uiState.documents.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                title = stringResource(R.string.library_empty_title),
                                body = stringResource(R.string.library_empty_body),
                                actionLabel = stringResource(R.string.library_import_2),
                                onAction = { filePickerLauncher.launch(arrayOf("*/*")) }
                            )
                            TextButton(onClick = onOpenPacks, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.library_see_packs))
                            }
                        }
                    }
                    items(uiState.folders, key = { it.category }) { folder ->
                        FolderRow(folder = folder, onOpen = { viewModel.openFolder(folder.category) })
                    }
                }
            } else if (uiState.openedFolder != null && uiState.searchQuery.isBlank()) {
                TextButton(onClick = viewModel::closeFolder) {
                    Text(stringResource(R.string.library_all_folders))
                }
                Text(
                    text = folderTitle(uiState.openedFolder!!),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (!uiState.showFolders && uiState.visibleDocuments.isEmpty()) {
                Text(
                    text = if (uiState.searchQuery.isNotBlank()) {
                        stringResource(R.string.library_no_documents_match, uiState.searchQuery)
                    } else {
                        stringResource(R.string.library_no_documents_in_this_folder)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!uiState.showFolders) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(uiState.visibleDocuments, key = { it.id }) { document ->
                        DocumentCard(
                            document = document,
                            isBusy = uiState.importingDocumentId == document.id,
                            needsReindex = document.id in uiState.reindexNeededIds,
                            progressText = uiState.importProgressText?.asString(),
                            onOpen = { viewModel.openDocument(document.id) },
                            onReindex = { viewModel.reindex(document.id) },
                            onDelete = { deleteCandidate = document }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentCard(
    document: KnowledgeDocument,
    isBusy: Boolean,
    needsReindex: Boolean,
    progressText: String?,
    onOpen: () -> Unit,
    onReindex: () -> Unit,
    onDelete: () -> Unit
) {
    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(document.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.assistant.ui.components.PillChip(text = document.category)
                Spacer(modifier = Modifier.width(8.dp))
                com.assistant.ui.components.PillChip(text = document.format.name)
                Spacer(modifier = Modifier.width(8.dp))
                StatusChip(status = document.status, failureReason = document.failureReason, needsReindex = needsReindex)
            }
            if (needsReindex) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.library_needs_reindex_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isBusy && progressText != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.height(16.dp).width(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(progressText, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onOpen, enabled = document.status == DocumentStatus.READY) { Text(stringResource(R.string.library_open)) }
                IconButton(onClick = onReindex, enabled = !isBusy) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.library_re_index))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.btn_delete))
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: DocumentStatus, failureReason: String?, needsReindex: Boolean) {
    val label = if (needsReindex) stringResource(R.string.library_needs_reindex) else when (status) {
        DocumentStatus.PENDING -> stringResource(R.string.library_pending)
        DocumentStatus.INDEXING -> stringResource(R.string.library_indexing)
        DocumentStatus.READY -> stringResource(R.string.library_ready)
        DocumentStatus.FAILED -> stringResource(R.string.library_failed) + (failureReason?.let { ": $it" } ?: "")
    }
    val tint = when {
        needsReindex -> MaterialTheme.colorScheme.tertiary
        else -> when (status) {
            DocumentStatus.READY -> MaterialTheme.colorScheme.primary
            DocumentStatus.FAILED -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    }
    com.assistant.ui.components.PillChip(
        text = label,
        containerColor = tint.copy(alpha = 0.16f),
        contentColor = tint,
    )
}

@Composable
private fun CategoryPickerDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var selected by remember { mutableStateOf(KNOWLEDGE_CATEGORIES.first()) }
    var expanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_import, fileName)) },
        text = {
            Column {
                Text(stringResource(R.string.library_category), style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Box(modifier = Modifier.fillMaxWidth()) {
                    FlatCard(modifier = Modifier.fillMaxWidth().clickable { expanded = true }) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selected)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        KNOWLEDGE_CATEGORIES.forEach { category ->
                            DropdownMenuItem(
                                text = { Text(category) },
                                onClick = { selected = category; expanded = false }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.library_import_2)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}

@Composable
private fun PassageViewerDialog(
    chunks: List<com.assistant.domain.knowledge.DocumentChunk>,
    documentTitle: String,
    onPractise: (topic: String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_indexed_passages)) },
        text = {
            if (chunks.isEmpty()) {
                Text(stringResource(R.string.library_no_passages_were_produced_from))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(chunks, key = { it.index }) { chunk ->
                        Column {
                            val label = listOfNotNull(
                                chunk.sectionTitle,
                                chunk.page?.let { "page $it" }
                            ).joinToString(" · ").ifBlank { "Passage ${chunk.index + 1}" }
                            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(chunk.text, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { onPractise(chunk.sectionTitle?.takeIf(String::isNotBlank) ?: documentTitle) }) {
                                Text(stringResource(R.string.library_practise_with_this))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.profile_close)) }
        }
    )
}

@Composable
private fun folderTitle(category: String): String =
    if (category == OTHER_FOLDER) stringResource(R.string.library_other) else category.replaceFirstChar { it.uppercase() }

@Composable
private fun FolderRow(folder: LibraryFolder, onOpen: () -> Unit) {
    FlatCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(folderTitle(folder.category), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (folder.documentCount == 1) "1 document" else "${folder.documentCount} documents",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
