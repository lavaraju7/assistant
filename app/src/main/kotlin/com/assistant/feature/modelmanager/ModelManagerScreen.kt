package com.assistant.feature.modelmanager

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.MoreVert
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.data.models.download.DownloadWaitReason
import com.assistant.data.models.install.ModelInstallState
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.ui.components.IconBadge
import com.assistant.ui.components.PillChip
import com.assistant.ui.components.readableContentWidth

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
    val value = bytes / Math.pow(1024.0, digitGroups.toDouble())
    return "%.1f %s".format(value, units[digitGroups])
}

fun queryFileName(context: Context, uri: Uri): String {
    var name = "model.gguf"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex != -1 && cursor.moveToFirst()) {
            name = cursor.getString(nameIndex)
        }
    }
    return name
}

@Composable
fun ModelManagerScreen(
    viewModel: ModelManagerViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = queryFileName(context, uri)
            context.contentResolver.openInputStream(uri)?.let { viewModel.importLocalFile(fileName, it) }
        }
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUserMessage()
        }
    }

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.models_title),
                onBack = onNavigateBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "banner") {
                StatusBanner(
                    readiness = uiState.availability.readiness,
                    modelCount = uiState.usableModelCount
                )
            }

            item(key = "installed_header") {
                SectionHeader(stringResource(R.string.models_on_device_section))
            }
            if (uiState.installedModels.isEmpty()) {
                item(key = "installed_empty") {
                    Text(
                        text = stringResource(R.string.models_no_installed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(uiState.installedModels, key = { "installed_${it.id}" }) { model ->
                    InstalledModelCard(
                        model = model,
                        isActive = model.id in uiState.loadedModelIds,
                        onDelete = { viewModel.requestDelete(model) }
                    )
                }
            }

            item(key = "storage") {
                StorageSummaryCard(
                    modelsUsed = uiState.storageStats.modelsUsedBytes,
                    freeStorage = uiState.storageStats.freeBytes,
                    totalStorage = uiState.storageStats.totalBytes
                )
            }

            item(key = "available_header") {
                SectionHeader(stringResource(R.string.models_available_section))
            }
            items(uiState.catalog, key = { "catalog_${it.model.id}" }) { entry ->
                CatalogModelCard(
                    entry = entry,
                    onDownload = { viewModel.requestDownload(entry.model) },
                    onCancel = { viewModel.cancelDownload(entry.model) },
                    onDismissFailure = { viewModel.dismissFailure(entry.model) }
                )
            }

            item(key = "import") {
                ImportCard(
                    importState = uiState.importState,
                    onImport = { filePickerLauncher.launch(arrayOf("*/*")) }
                )
            }
        }
    }

    uiState.pendingDownload?.let { pending ->
        DownloadConfirmDialog(
            model = pending.model,
            wifiOnly = pending.wifiOnly,
            onToggleWifi = viewModel::toggleWifiOnly,
            onConfirm = viewModel::confirmDownload,
            onDismiss = viewModel::cancelConfirmation
        )
    }

    uiState.pendingDelete?.let { model ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text(stringResource(R.string.delete_confirm_title, model.displayName)) },
            text = { Text(stringResource(R.string.delete_confirm_message, formatBytes(model.sizeBytes))) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDelete) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    (uiState.importState as? ImportUiState.Failed)?.let { failed ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportState,
            title = { Text(stringResource(R.string.import_failed_title)) },
            text = { Text(failed.error) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissImportState) { Text(stringResource(R.string.btn_dismiss)) }
            }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
fun StorageSummaryCard(
    modelsUsed: Long,
    freeStorage: Long,
    totalStorage: Long
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Default.Storage)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.storage_models_total, formatBytes(modelsUsed)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    stringResource(R.string.storage_device_summary, formatBytes(freeStorage), formatBytes(totalStorage)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                // Share of the whole device that is in use, so the bar matches the text above it.
                val usedFraction = if (totalStorage > 0) {
                    ((totalStorage - freeStorage).toFloat() / totalStorage).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(progress = { usedFraction }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CatalogModelCard(
    entry: CatalogEntry,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismissFailure: () -> Unit
) {
    val model = entry.model
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon = Icons.Default.Memory, size = 40.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    PillChip(text = roleLabel(model.role))
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                stringResource(
                    R.string.model_meta_size_ram,
                    formatBytes(model.sizeBytes),
                    formatBytes(model.minRamMb * 1024L * 1024L)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(R.string.model_meta_license, model.license),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            when (val state = entry.installState) {
                is ModelInstallState.Downloading -> DownloadProgressSection(state, onCancel)
                ModelInstallState.Verifying -> VerifyingSection()
                is ModelInstallState.Failed -> FailedSection(state.message, onRetry = onDownload, onDismiss = onDismissFailure)
                null -> if (entry.isInstalled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.model_status_installed),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = onDownload,
                        enabled = model.downloadFiles.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_download))
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadProgressSection(state: ModelInstallState.Downloading, onCancel: () -> Unit) {
    val hasTotal = state.totalBytes > 0
    val started = state.bytesDownloaded > 0
    if (hasTotal && started) {
        val fraction = (state.bytesDownloaded.toDouble() / state.totalBytes).coerceIn(0.0, 1.0)
        LinearProgressIndicator(progress = { fraction.toFloat() }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        val label = when {
            hasTotal && started -> stringResource(
                R.string.download_progress,
                ((state.bytesDownloaded * 100) / state.totalBytes).toInt().coerceIn(0, 100),
                formatBytes(state.bytesDownloaded),
                formatBytes(state.totalBytes)
            )
            started -> stringResource(R.string.download_progress_unknown_total, formatBytes(state.bytesDownloaded))
            else -> stringResource(R.string.download_starting)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = onCancel) { Text(stringResource(R.string.btn_cancel)) }
    }
    state.waitReason?.let { reason ->
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(
                    when (reason) {
                        DownloadWaitReason.WAITING_FOR_WIFI -> R.string.download_waiting_wifi
                        DownloadWaitReason.WAITING_FOR_NETWORK -> R.string.download_waiting_network
                        DownloadWaitReason.WAITING_TO_RETRY -> R.string.download_waiting_retry
                        DownloadWaitReason.OTHER -> R.string.download_waiting_other
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VerifyingSection() {
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        stringResource(R.string.download_verifying),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun FailedSection(message: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                stringResource(R.string.download_failed_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error
            )
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_dismiss)) }
        Spacer(modifier = Modifier.width(8.dp))
        Button(onClick = onRetry) { Text(stringResource(R.string.btn_retry)) }
    }
}

@Composable
private fun InstalledModelCard(
    model: InstalledModel,
    isActive: Boolean,
    onDelete: () -> Unit
) {
    var menuOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                androidx.compose.material.icons.Icons.Default.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    stringResource(R.string.model_meta_installed, formatBytes(model.sizeBytes), model.runtime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillChip(text = roleLabel(model.role))
                    if (isActive) {
                        PillChip(
                            text = stringResource(R.string.model_active),
                            containerColor = androidx.compose.ui.graphics.Color(0xFF2E7D32).copy(alpha = 0.25f),
                            contentColor = androidx.compose.ui.graphics.Color(0xFF81C784)
                        )
                    }
                }
                if (model.status == ModelStatus.INCOMPATIBLE) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.model_status_incompatible),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Box {
                androidx.compose.material3.IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        androidx.compose.material.icons.Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.model_more_actions, model.displayName)
                    )
                }
                androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/** Top banner (SPEC.md S7, H8): never "ready" while the chat model is missing. */
@Composable
private fun StatusBanner(readiness: com.assistant.domain.model.ModelReadiness, modelCount: Int) {
    val ready = readiness != com.assistant.domain.model.ModelReadiness.MISSING
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (ready) androidx.compose.ui.graphics.Color(0xFF2E7D32).copy(alpha = 0.18f)
            else MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (ready) androidx.compose.material.icons.Icons.Default.CheckCircle
                else androidx.compose.material.icons.Icons.Default.Warning,
                contentDescription = null,
                tint = if (ready) androidx.compose.ui.graphics.Color(0xFF81C784) else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    stringResource(if (ready) R.string.models_banner_ready else R.string.models_banner_missing),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when (readiness) {
                        com.assistant.domain.model.ModelReadiness.LOADED -> androidx.compose.ui.res.pluralStringResource(R.plurals.models_banner_ready_loaded, modelCount, modelCount)
                        com.assistant.domain.model.ModelReadiness.INSTALLED_NOT_LOADED -> androidx.compose.ui.res.pluralStringResource(R.plurals.models_banner_ready_idle, modelCount, modelCount)
                        com.assistant.domain.model.ModelReadiness.MISSING -> stringResource(R.string.models_banner_missing_desc)
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ImportCard(importState: ImportUiState, onImport: () -> Unit) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.models_import_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (importState is ImportUiState.Importing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    stringResource(R.string.import_progress, formatBytes(importState.bytesCopied)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.btn_import))
            }
        }
    }
}

@Composable
private fun roleLabel(role: ModelRole): String = stringResource(
    when (role) {
        ModelRole.CHAT -> R.string.model_role_chat
        ModelRole.CHAT_FALLBACK -> R.string.model_role_chat_fallback
        ModelRole.ASR -> R.string.model_role_asr
        ModelRole.EMBEDDING -> R.string.model_role_embedding
        ModelRole.VAD -> R.string.model_role_vad
        ModelRole.TTS -> R.string.model_role_tts
        ModelRole.ASR_ALIGNER -> R.string.model_role_asr_aligner
    }
)

@Composable
fun DownloadConfirmDialog(
    model: CatalogModel,
    wifiOnly: Boolean,
    onToggleWifi: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // Every host the model's files come from (a multi-file model may use more than one).
    val host = remember(model) {
        model.downloadFiles
            .map { it.downloadUrl.substringAfter("://").substringBefore("/") }
            .distinct()
            .joinToString()
            .ifEmpty { "Unknown" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.download_confirm_title)) },
        text = {
            Column {
                Text(model.displayName, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.download_host_label, host))
                Text(stringResource(R.string.download_size_label, formatBytes(model.sizeBytes)))
                Text(stringResource(R.string.download_license_label, model.license))
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(checked = wifiOnly, onCheckedChange = onToggleWifi)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.download_wifi_only), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.btn_confirm_download)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}
