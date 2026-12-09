package com.assistant.feature.packs

import com.assistant.ui.asString
import com.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.domain.evaluation.CoachingPack
import kotlinx.coroutines.launch
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoachingPacksScreen(
    viewModel: CoachingPacksViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var deleteCandidate by remember { mutableStateOf<CoachingPack?>(null) }
    var importErrorDialogText by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (json != null) {
                    viewModel.importPack(json)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                importErrorDialogText = context.getString(R.string.packs_failed_to_read_file, e.message.orEmpty())
            }
        }
    }

    val userMessage = uiState.userMessage?.asString()
    LaunchedEffect(userMessage) {
        userMessage?.let { msg ->
            coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
            viewModel.clearMessages()
        }
    }

    val errorMessage = uiState.errorMessage?.asString()
    LaunchedEffect(errorMessage) {
        errorMessage?.let { err ->
            importErrorDialogText = err
            viewModel.clearMessages()
        }
    }

    // Delete confirmation dialog
    deleteCandidate?.let { pack ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.packs_delete_coaching_pack)) },
            text = { Text(stringResource(R.string.packs_delete_version_this_action_cannot, pack.name, pack.version)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePack(pack.id, pack.version)
                    deleteCandidate = null
                }) {
                    Text(stringResource(R.string.btn_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    // Validation / Import Error Dialog
    importErrorDialogText?.let { errorText ->
        AlertDialog(
            onDismissRequest = { importErrorDialogText = null },
            icon = { Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.packs_pack_validation_error)) },
            text = { Text(errorText) },
            confirmButton = {
                TextButton(onClick = { importErrorDialogText = null }) {
                    Text(stringResource(R.string.btn_dismiss))
                }
            }
        )
    }

    // Pack Details Dialog
    uiState.selectedPackDetails?.let { pack ->
        PackDetailsDialog(
            pack = pack,
            onDismiss = { viewModel.hidePackDetails() }
        )
    }

    // Version History & Rollback Dialog
    uiState.selectedPackForVersions?.let { packGroup ->
        VersionHistoryDialog(
            packGroup = packGroup,
            onActivate = { id, ver -> viewModel.activatePack(id, ver) },
            onDelete = { id, ver -> viewModel.deletePack(id, ver) },
            onDismiss = { viewModel.hideVersionHistory() }
        )
    }

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.packs_title),
                onBack = onNavigateBack,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { filePickerLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.packs_import_coaching_pack))
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.packs_coaching_policies_rubrics_and_exercises),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (uiState.packGroups.isEmpty()) {
                Text(
                    text = stringResource(R.string.packs_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(uiState.packGroups, key = { it.id }) { group ->
                        PackGroupCard(
                            packGroup = group,
                            onActivate = { id, ver -> viewModel.activatePack(id, ver) },
                            onShowDetails = { pack -> viewModel.showPackDetails(pack) },
                            onShowVersions = { g -> viewModel.showVersionHistory(g) },
                            onDelete = { pack -> deleteCandidate = pack }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PackGroupCard(
    packGroup: PackGroupUi,
    onActivate: (String, String) -> Unit,
    onShowDetails: (CoachingPack) -> Unit,
    onShowVersions: (PackGroupUi) -> Unit,
    onDelete: (CoachingPack) -> Unit
) {
    val pack = packGroup.currentPack
    val totalDimensions = pack.rubrics.sumOf { it.dimensions.size }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (packGroup.isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = packGroup.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                if (packGroup.isActive) {
                    AssistChip(
                        onClick = {},
                        label = { Text(stringResource(R.string.model_active)) },
                        leadingIcon = {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            labelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SuggestionChip(
                    onClick = {},
                    label = { Text(if (packGroup.isBuiltIn) stringResource(R.string.packs_builtin_badge) else stringResource(R.string.packs_custom_badge)) }
                )
                Spacer(modifier = Modifier.width(8.dp))
                SuggestionChip(
                    onClick = {},
                    label = { Text("v${pack.version}") }
                )
                if (packGroup.allVersions.size > 1) {
                    Spacer(modifier = Modifier.width(8.dp))
                    SuggestionChip(
                        onClick = { onShowVersions(packGroup) },
                        label = { Text(stringResource(R.string.packs_versions, packGroup.allVersions.size)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = packGroup.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.packs_rubric_s_dimensions_exercise_s, pack.rubrics.size, totalDimensions, pack.exercises.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!packGroup.isActive) {
                    Button(onClick = { onActivate(packGroup.id, pack.version) }) {
                        Text(stringResource(R.string.packs_btn_activate))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }

                OutlinedButton(onClick = { onShowDetails(pack) }) {
                    Text(stringResource(R.string.packs_btn_details))
                }
                Spacer(modifier = Modifier.width(8.dp))

                OutlinedButton(onClick = { onShowVersions(packGroup) }) {
                    Text(stringResource(R.string.packs_btn_versions))
                }

                if (!packGroup.isBuiltIn) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(onClick = { onDelete(pack) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.btn_delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun PackDetailsDialog(
    pack: CoachingPack,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(pack.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.packs_id_v, pack.id, pack.version),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    Text(pack.description, style = MaterialTheme.typography.bodyMedium)
                }

                if (pack.instructions.isNotBlank()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.packs_coaching_instructions), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(pack.instructions, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (pack.questionGuidance.isNotBlank()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.packs_question_guidance), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(pack.questionGuidance, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                item {
                    Text(stringResource(R.string.packs_rubrics, pack.rubrics.size), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                }

                items(pack.rubrics, key = { it.id }) { rubric ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${rubric.id} (v${rubric.version})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(6.dp))
                            rubric.dimensions.forEach { dim ->
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                Text("• ${dim.name} (${dim.key})", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
                                Column(modifier = Modifier.padding(start = 12.dp, top = 2.dp)) {
                                    dim.bandDescriptors.forEachIndexed { idx, desc ->
                                        Text(stringResource(R.string.packs_band, idx + 1, desc), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                if (pack.exercises.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.packs_exercises, pack.exercises.size), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    }

                    items(pack.exercises, key = { it.id }) { ex ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(ex.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text("${ex.durationSec}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(ex.prompt, style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(stringResource(R.string.packs_target_skills, ex.targetSkills.joinToString(", ")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.profile_close))
            }
        }
    )
}

@Composable
private fun VersionHistoryDialog(
    packGroup: PackGroupUi,
    onActivate: (String, String) -> Unit,
    onDelete: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var deleteCandidateVer by remember { mutableStateOf<String?>(null) }

    deleteCandidateVer?.let { ver ->
        AlertDialog(
            onDismissRequest = { deleteCandidateVer = null },
            title = { Text(stringResource(R.string.packs_delete_version)) },
            text = { Text(stringResource(R.string.packs_delete_version_of, ver, packGroup.name)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(packGroup.id, ver)
                    deleteCandidateVer = null
                }) {
                    Text(stringResource(R.string.btn_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidateVer = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.packs_version_history_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(packGroup.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.packs_every_installed_version_is_kept),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(packGroup.allVersions, key = { it.version }) { packVer ->
                        val isActive = packVer.version == packGroup.activeVersion
                        val isOlder = packGroup.activeVersion != null &&
                                CoachingPacksViewModel.compareSemver(packVer.version, packGroup.activeVersion) < 0

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("v${packVer.version}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                        if (isActive) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            SuggestionChip(
                                                onClick = {},
                                                label = { Text(stringResource(R.string.model_active)) }
                                            )
                                        }
                                    }
                                    Text(
                                        stringResource(R.string.packs_rubric_s_exercise_s, packVer.rubrics.size, packVer.exercises.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isActive) {
                                        Button(
                                            onClick = { onActivate(packGroup.id, packVer.version) },
                                            modifier = Modifier.padding(end = 4.dp)
                                        ) {
                                            if (isOlder) {
                                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(stringResource(R.string.packs_btn_rollback))
                                            } else {
                                                Text(stringResource(R.string.packs_btn_activate))
                                            }
                                        }
                                    }

                                    if (!packGroup.isBuiltIn && packGroup.allVersions.size > 1) {
                                        IconButton(onClick = { deleteCandidateVer = packVer.version }) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.packs_delete_version_2), tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.profile_close))
            }
        }
    )
}
