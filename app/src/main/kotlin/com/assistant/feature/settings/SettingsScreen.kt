package com.assistant.feature.settings

import com.assistant.ui.components.FlatCard
import com.assistant.ui.asString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Switch
import com.assistant.domain.speech.live.LiveCoachLevel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.assistant.domain.speech.DictationFit
import com.assistant.ui.components.DictationMic
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.profile.ThemeChoice
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.components.VButton
import com.assistant.ui.components.VOutlinedButton

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToRecordings: () -> Unit = {},
    onNavigateToPacks: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToProgress: () -> Unit = {},
    onNavigateToPriorities: () -> Unit = {},
    onResetCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportAllData { context.contentResolver.openOutputStream(uri) }
        }
    }

    SettingsContent(
        uiState = uiState,
        onNameChanged = viewModel::onNameChanged,
        onGoalsChanged = viewModel::onGoalsChanged,
        onTemperatureChanged = viewModel::onTemperatureChanged,
        onContextLengthChanged = viewModel::onContextLengthChanged,
        onThemeChosen = viewModel::onThemeChosen,
        onFocusModeChosen = viewModel::onFocusModeChosen,
        onSetAudioRetentionPolicy = viewModel::setAudioRetentionPolicy,
        onSetLiveCoachLevel = viewModel::setLiveCoachLevel,
        onSetLiveCoachVibration = viewModel::setLiveCoachVibration,
        onAddUnambiguousFiller = viewModel::addUnambiguousFiller,
        onAddContextDependentFiller = viewModel::addContextDependentFiller,
        onRemoveFiller = viewModel::removeFiller,
        onResetFillerLexicon = viewModel::resetFillerLexicon,
        onSpeakingTargetsChanged = viewModel::onSpeakingTargetsChanged,
        onSaveSpeakingTargets = viewModel::saveSpeakingTargets,
        onResetSpeakingTargets = viewModel::resetSpeakingTargets,
        onSaveProfile = viewModel::saveProfile,
        onExportAllData = {
            exportLauncher.launch("assistant_export_${System.currentTimeMillis()}.zip")
        },
        onResetAllData = { viewModel.resetAllData(onResetCompleted) },
        onNavigateBack = onNavigateBack,
        onNavigateToModels = onNavigateToModels,
        onNavigateToRecordings = onNavigateToRecordings,
        onNavigateToPacks = onNavigateToPacks,
        onNavigateToProfile = onNavigateToProfile,
        onNavigateToProgress = onNavigateToProgress,
        onNavigateToPriorities = onNavigateToPriorities,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onNameChanged: (String) -> Unit,
    onGoalsChanged: (String) -> Unit,
    onTemperatureChanged: (Float) -> Unit,
    onContextLengthChanged: (Int) -> Unit,
    onThemeChosen: (ThemeChoice) -> Unit = {},
    onFocusModeChosen: (Boolean) -> Unit = {},
    onSetAudioRetentionPolicy: (AudioRetentionPolicy) -> Unit = {},
    onSetLiveCoachLevel: (LiveCoachLevel) -> Unit = {},
    onSetLiveCoachVibration: (Boolean) -> Unit = {},
    onAddUnambiguousFiller: (String) -> Unit = {},
    onAddContextDependentFiller: (String) -> Unit = {},
    onRemoveFiller: (String) -> Unit = {},
    onResetFillerLexicon: () -> Unit = {},
    onSpeakingTargetsChanged: (Double, Double, Double) -> Unit = { _, _, _ -> },
    onSaveSpeakingTargets: () -> Unit = {},
    onResetSpeakingTargets: () -> Unit = {},
    onSaveProfile: () -> Unit,
    onExportAllData: () -> Unit = {},
    onResetAllData: () -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToRecordings: () -> Unit = {},
    onNavigateToPacks: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToProgress: () -> Unit = {},
    onNavigateToPriorities: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showResetDialog by remember { mutableStateOf(false) }
    var showAddFillerDialog by remember { mutableStateOf(false) }
    var showResetFillersDialog by remember { mutableStateOf(false) }
    var showResetTargetsDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            com.assistant.ui.components.ScreenTopBar(
                title = stringResource(R.string.settings_title),
                onBack = onNavigateBack,
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsGroupTitle(stringResource(R.string.settings_group_learning), stringResource(R.string.settings_group_learning_desc))
            VOutlinedButton(
                onClick = onNavigateToPriorities,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.settings_btn_priorities))
            }
            // Focus mode leads the Practice section: it changes what recording looks like, so it is shown
            // first, larger, and says whether it is on (DESIGN-SPEC.md 6.6, Settings).
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.CenterFocusStrong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.settings_focus_label), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(if (uiState.focusMode) R.string.settings_focus_on else R.string.settings_focus_off),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (uiState.focusMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            stringResource(R.string.settings_focus_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = uiState.focusMode, onCheckedChange = onFocusModeChosen)
                }
            }
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Live coach (P2.3, LC5)
                    Text(
                        text = stringResource(R.string.settings_live_coach_label),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_live_coach_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            LiveCoachLevel.OFF to R.string.settings_live_coach_off,
                            LiveCoachLevel.GENTLE to R.string.settings_live_coach_gentle,
                            LiveCoachLevel.ACTIVE to R.string.settings_live_coach_active
                        ).forEach { (level, label) ->
                            FilterChip(
                                selected = uiState.liveCoachLevel == level,
                                onClick = { onSetLiveCoachLevel(level) },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_live_coach_vibrate),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = uiState.liveCoachVibration,
                            enabled = uiState.liveCoachLevel != LiveCoachLevel.OFF,
                            onCheckedChange = onSetLiveCoachVibration
                        )
                    }

                }
            }
            SettingsGroupTitle(stringResource(R.string.settings_group_speaking), stringResource(R.string.settings_group_speaking_desc))
            SpeakingTargetsCard(
                targets = uiState.speakingTargets,
                usual = uiState.usualSpeaking,
                onChange = onSpeakingTargetsChanged,
                onChangeFinished = onSaveSpeakingTargets,
                onReset = { showResetTargetsDialog = true }
            )
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Filler Lexicon
                    Text(
                        text = stringResource(R.string.settings_fillers_label),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_fillers_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_fillers_unambiguous),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.settings_fillers_unambiguous_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        uiState.fillerLexicon.unambiguous.sorted().forEach { word ->
                            InputChip(
                                selected = false,
                                onClick = { },
                                label = { Text(word) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { onRemoveFiller(word) },
                                        modifier = Modifier.size(16.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.settings_remove, word), modifier = Modifier.size(14.dp))
                                    }
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_fillers_context),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.settings_fillers_context_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        uiState.fillerLexicon.contextDependent.sorted().forEach { phrase ->
                            InputChip(
                                selected = false,
                                onClick = { },
                                label = { Text(phrase) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { onRemoveFiller(phrase) },
                                        modifier = Modifier.size(16.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.settings_remove, phrase), modifier = Modifier.size(14.dp))
                                    }
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VOutlinedButton(
                            onClick = { showAddFillerDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.settings_add_filler))
                        }
                        VOutlinedButton(
                            onClick = { showResetFillersDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.settings_reset))
                        }
                    }
                }
            }

            SettingsGroupTitle(stringResource(R.string.settings_group_profile), stringResource(R.string.settings_group_profile_desc))
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = uiState.name,
                        onValueChange = onNameChanged,
                        label = { Text(stringResource(R.string.onboarding_name_label)) },
                        trailingIcon = { DictationMic("settings_name", uiState.name, onNameChanged, fit = DictationFit.LINE) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = uiState.goals,
                        onValueChange = onGoalsChanged,
                        label = { Text(stringResource(R.string.onboarding_goals_label)) },
                        trailingIcon = { DictationMic("settings_goals", uiState.goals, onGoalsChanged) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiState.isSaved) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.settings_saved), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        VButton(onClick = onSaveProfile) {
                            Text(stringResource(R.string.settings_save_changes))
                        }
                    }
                }
            }

            // Quick link to profile and memory (M8 Task 4)
            VOutlinedButton(
                onClick = onNavigateToProfile,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.settings_profile_coaching_memory))
            }

            Spacer(modifier = Modifier.height(8.dp))

            SettingsGroupTitle(stringResource(R.string.settings_group_models), stringResource(R.string.settings_group_models_desc))
            // Quick link to models
            VOutlinedButton(
                onClick = onNavigateToModels,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.settings_manage_models_storage))
            }

            // Quick link to recording storage (M4 Task 8)
            VOutlinedButton(
                onClick = onNavigateToRecordings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.settings_btn_manage_recordings))
            }

            // Quick link to coaching packs (M7 Task 8)
            VOutlinedButton(
                onClick = onNavigateToPacks,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.settings_btn_manage_packs))
            }

            com.assistant.ui.components.ExpandableSection(title = stringResource(R.string.settings_generation_section)) {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_temperature_label, uiState.temperature),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_controls_randomness_lower_is_more),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = uiState.temperature,
                        onValueChange = { onTemperatureChanged(Math.round(it * 100f) / 100f) },
                        valueRange = 0.1f..1.5f,
                        steps = 13,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.settings_context_label, uiState.contextLength),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_maximum_prompt_context_memory_allocated),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(2048, 4096, 8192).forEach { ctx ->
                            FilterChip(
                                selected = uiState.contextLength == ctx,
                                onClick = { onContextLengthChanged(ctx) },
                                label = { Text("$ctx") }
                            )
                        }
                    }
                }
            }
            }


            SettingsGroupTitle(stringResource(R.string.settings_group_privacy), stringResource(R.string.settings_group_privacy_desc))
            FlatCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.privacy_architecture_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.privacy_architecture_desc),
                        style = MaterialTheme.typography.bodySmall
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.privacy_encryption_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.privacy_encryption_desc),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Retention
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_retention_label),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_retention_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.audioRetentionPolicy == AudioRetentionPolicy.KEEP_FOREVER,
                            onClick = { onSetAudioRetentionPolicy(AudioRetentionPolicy.KEEP_FOREVER) },
                            label = { Text(stringResource(R.string.settings_retention_forever)) }
                        )
                        FilterChip(
                            selected = uiState.audioRetentionPolicy == AudioRetentionPolicy.THIRTY_DAYS,
                            onClick = { onSetAudioRetentionPolicy(AudioRetentionPolicy.THIRTY_DAYS) },
                            label = { Text(stringResource(R.string.settings_retention_30_days)) }
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    FilterChip(
                        selected = uiState.audioRetentionPolicy == AudioRetentionPolicy.DELETE_AFTER_ANALYSIS,
                        onClick = { onSetAudioRetentionPolicy(AudioRetentionPolicy.DELETE_AFTER_ANALYSIS) },
                        label = { Text(stringResource(R.string.settings_retention_delete_after)) }
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }

            // Export personal data to ZIP (D19, M9 Task 1)
            VOutlinedButton(
                onClick = onExportAllData,
                enabled = !uiState.isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (uiState.isExporting) stringResource(R.string.settings_exporting_zip) else stringResource(R.string.settings_export_personal_data_zip))
            }

            if (uiState.exportStatusMessage != null) {
                Text(
                    text = uiState.exportStatusMessage.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            SettingsGroupTitle(stringResource(R.string.settings_group_appearance), stringResource(R.string.settings_group_appearance_desc))
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme_label),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_theme_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeChoice.LIGHT to R.string.settings_theme_light,
                            ThemeChoice.DARK to R.string.settings_theme_dark,
                            ThemeChoice.SYSTEM to R.string.settings_theme_system
                        ).forEach { (choice, label) ->
                            FilterChip(
                                selected = uiState.themeChoice == choice,
                                onClick = { onThemeChosen(choice) },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                }
            }

            SettingsGroupTitle(stringResource(R.string.settings_group_about))
            AboutCard()

            // Deleting everything is its own section, and asks first.
            SettingsGroupTitle(stringResource(R.string.settings_group_delete), stringResource(R.string.settings_group_delete_desc))
            VOutlinedButton(
                onClick = { showResetDialog = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.btn_clear_data))
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        if (showAddFillerDialog) {
            AddFillerWordDialog(
                onDismiss = { showAddFillerDialog = false },
                onAddUnambiguous = {
                    onAddUnambiguousFiller(it)
                    showAddFillerDialog = false
                },
                onAddContextDependent = {
                    onAddContextDependentFiller(it)
                    showAddFillerDialog = false
                }
            )
        }

        if (showResetFillersDialog) {
            AlertDialog(
                onDismissRequest = { showResetFillersDialog = false },
                title = { Text(stringResource(R.string.settings_reset_fillers_title)) },
                text = { Text(stringResource(R.string.settings_reset_fillers_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        showResetFillersDialog = false
                        onResetFillerLexicon()
                    }) { Text(stringResource(R.string.settings_reset_fillers_confirm)) }
                },
                dismissButton = { TextButton(onClick = { showResetFillersDialog = false }) { Text(stringResource(R.string.btn_cancel)) } }
            )
        }

        if (showResetTargetsDialog) {
            AlertDialog(
                onDismissRequest = { showResetTargetsDialog = false },
                title = { Text(stringResource(R.string.settings_reset_targets_title)) },
                text = { Text(stringResource(R.string.settings_reset_targets_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        showResetTargetsDialog = false
                        onResetSpeakingTargets()
                    }) { Text(stringResource(R.string.settings_reset_targets_confirm)) }
                },
                dismissButton = { TextButton(onClick = { showResetTargetsDialog = false }) { Text(stringResource(R.string.btn_cancel)) } }
            )
        }

        if (showResetDialog) {
            AlertDialog(
                onDismissRequest = { showResetDialog = false },
                icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = { Text(stringResource(R.string.settings_delete_everything)) },
                text = { Text(stringResource(R.string.settings_this_will_permanently_wipe_all)) },
                confirmButton = {
                    VButton(
                        onClick = {
                            showResetDialog = false
                            onResetAllData()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(R.string.settings_reset_everything))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }
    }
}

@Composable
fun AddFillerWordDialog(
    onDismiss: () -> Unit,
    onAddUnambiguous: (String) -> Unit,
    onAddContextDependent: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var isUnambiguous by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_add_filler_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.settings_filler_input_label)) },
                    trailingIcon = { DictationMic("settings_filler", text, { text = it }, fit = DictationFit.LINE) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = isUnambiguous,
                                onClick = { isUnambiguous = true },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isUnambiguous,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_filler_type_unambiguous),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = !isUnambiguous,
                                onClick = { isUnambiguous = false },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = !isUnambiguous,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_filler_type_context),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            VButton(
                onClick = {
                    val trimmed = text.trim()
                    if (trimmed.isNotBlank()) {
                        if (isUnambiguous) {
                            onAddUnambiguous(trimmed)
                        } else {
                            onAddContextDependent(trimmed)
                        }
                    }
                },
                enabled = text.trim().isNotBlank()
            ) {
                Text(stringResource(R.string.profile_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

/** The version and the licences of what ships inside the app (DESIGN-SPEC.md 2.3, 6.6). */
@Composable
private fun AboutCard() {
    val context = LocalContext.current
    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.settings_about_version, com.assistant.BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.settings_about_model_licences),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    com.assistant.ui.components.ExpandableSection(title = stringResource(R.string.settings_about_font)) {
        val licence = remember {
            context.resources.openRawResource(R.raw.plus_jakarta_sans_ofl).bufferedReader().use { it.readText() }
        }
        Text(licence, style = MaterialTheme.typography.bodySmall)
    }
}

/** A section's heading: a rule above, the name, and one line saying what the section holds. */
@Composable
private fun SettingsGroupTitle(text: String, description: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() }
        )
        if (description != null) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
