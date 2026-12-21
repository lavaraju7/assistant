package com.assistant.feature.setup

import com.assistant.ui.components.FlatCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.data.models.download.DownloadWaitReason
import com.assistant.domain.setup.Capability
import com.assistant.domain.setup.SetupIssue
import com.assistant.ui.components.ErrorPanel
import com.assistant.ui.components.ProcessingStagesCard
import com.assistant.ui.components.formatBytes
import com.assistant.ui.components.VButton
import com.assistant.ui.components.VOutlinedButton

/**
 * Installs the recommended models in one go (PLAN.md U1c): the set and its total size, one Install,
 * and for each model its steps, retry and cancel. Nothing starts until Install is tapped.
 */
@Composable
fun SetupPanel(
    modifier: Modifier = Modifier,
    /** False where another button on the screen is the primary one (onboarding's last step). */
    installIsPrimary: Boolean = true,
    viewModel: SetupViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(32.dp))
            return@Column
        }
        val check = state.check
        val space = check?.issues?.filterIsInstance<SetupIssue.NotEnoughSpace>()?.firstOrNull()
        val cannotRun = check?.issues?.filterIsInstance<SetupIssue.CannotRun>().orEmpty()

        if (space != null) {
            ErrorPanel(
                title = stringResource(R.string.setup_no_space_title),
                detail = stringResource(
                    R.string.setup_no_space_body, formatBytes(space.neededBytes), formatBytes(space.freeBytes), formatBytes(space.missingBytes)
                ),
                kept = stringResource(R.string.setup_works_now, capabilityList(check.worksNow))
            )
        }
        cannotRun.forEach { issue ->
            ErrorPanel(
                title = stringResource(R.string.setup_cannot_run_title, issue.model.displayName),
                detail = stringResource(R.string.setup_cannot_run_body, issue.model.minRamMb, issue.deviceRamMb),
                kept = stringResource(R.string.setup_works_after, capabilityList(check!!.worksAfterInstall))
            )
        }

        state.rows.forEach { row ->
            SetupRowCard(
                row = row,
                onRetry = { row.model?.let(viewModel::retry) },
                onCancel = { row.model?.let(viewModel::cancel) }
            )
        }

        if (state.startable.isNotEmpty() || state.isBusy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = state.wifiOnly, onCheckedChange = viewModel::setWifiOnly, enabled = !state.isBusy)
                Text(stringResource(R.string.setup_wifi_only), style = MaterialTheme.typography.bodyMedium)
            }
            val installText = stringResource(R.string.setup_install, formatBytes(check?.downloadBytes ?: 0L))
            val installEnabled = space == null && state.startable.isNotEmpty() && !state.isBusy
            if (installIsPrimary) {
                VButton(onClick = viewModel::install, enabled = installEnabled, modifier = Modifier.fillMaxWidth()) {
                    Text(installText)
                }
            } else {
                VOutlinedButton(onClick = viewModel::install, enabled = installEnabled, modifier = Modifier.fillMaxWidth()) {
                    Text(installText)
                }
            }
        }
        MicTestCard(canTest = state.canTestMicrophone)
        if (state.isDone) {
            Text(
                text = stringResource(R.string.setup_done),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SetupRowCard(row: SetupRow, onRetry: () -> Unit, onCancel: () -> Unit) {
    val progress = row.progress
    if (progress != null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ProcessingStagesCard(
                title = row.name,
                progress = progress,
                detail = row.fraction?.let { stringResource(R.string.setup_percent, (it * 100).toInt()) },
                onCancel = onCancel.takeIf { row.status == SetupRowStatus.DOWNLOADING }
            )
            row.fraction?.takeIf { row.status == SetupRowStatus.DOWNLOADING }?.let {
                LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
            }
            row.waitReason?.let {
                Text(stringResource(waitText(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (row.status == SetupRowStatus.FAILED) {
                Text(row.failure.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                VOutlinedButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.setup_retry)) }
            }
        }
        return
    }
    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(roleText(row.role)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatBytes(row.sizeBytes), style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = stringResource(
                        when (row.status) {
                            SetupRowStatus.INSTALLED -> R.string.setup_status_installed
                            SetupRowStatus.CANNOT_RUN -> R.string.setup_status_cannot_run
                            else -> R.string.setup_status_waiting
                        }
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun capabilityList(capabilities: Set<Capability>): String {
    val names = Capability.entries.filter { it in capabilities }.map { stringResource(capabilityText(it)) }
    return names.joinToString(", ")
}

private fun capabilityText(capability: Capability): Int = when (capability) {
    Capability.RECORD_AND_MEASURE -> R.string.setup_cap_record
    Capability.TRANSCRIPT -> R.string.setup_cap_transcript
    Capability.AI_FEEDBACK -> R.string.setup_cap_feedback
    Capability.KNOWLEDGE_SEARCH -> R.string.setup_cap_search
}

private fun roleText(role: com.assistant.domain.model.ModelRole): Int = when (role) {
    com.assistant.domain.model.ModelRole.CHAT, com.assistant.domain.model.ModelRole.CHAT_FALLBACK -> R.string.setup_role_chat
    com.assistant.domain.model.ModelRole.ASR -> R.string.setup_role_asr
    com.assistant.domain.model.ModelRole.VAD -> R.string.setup_role_vad
    com.assistant.domain.model.ModelRole.EMBEDDING -> R.string.setup_role_embedding
    else -> R.string.setup_role_other
}

private fun waitText(reason: DownloadWaitReason): Int = when (reason) {
    DownloadWaitReason.WAITING_FOR_WIFI -> R.string.setup_wait_wifi
    DownloadWaitReason.WAITING_FOR_NETWORK -> R.string.setup_wait_network
    DownloadWaitReason.WAITING_TO_RETRY -> R.string.setup_wait_retry
    DownloadWaitReason.OTHER -> R.string.setup_wait_other
}

/**
 * Say one sentence and see the words (PLAN.md U1d). It uses the same mic as every text field, so a
 * denied permission opens the same way to Settings, and a silent or busy microphone gets the same
 * plain message. Nothing is saved: the audio is deleted at once.
 */
@Composable
private fun MicTestCard(canTest: Boolean) {
    var heard by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.mic_test_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (!canTest) {
                Text(
                    stringResource(R.string.mic_test_needs_model),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            Text(stringResource(R.string.mic_test_instruction), style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.assistant.ui.components.DictationMic(
                    owner = "mic_test",
                    text = heard,
                    // One sentence at a time: each test replaces the last words.
                    onTextChange = { heard = it.substringAfterLast("\n").trim() },
                    fit = com.assistant.domain.speech.DictationFit.TEXT
                )
                Text(
                    text = if (heard.isBlank()) stringResource(R.string.mic_test_waiting) else "\"$heard\"",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            if (heard.isNotBlank()) {
                Text(
                    stringResource(R.string.mic_test_works),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/** The setup panel as its own screen: where Home's "a model is missing" line leads (PLAN.md U1e). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(onNavigateBack: () -> Unit, onOpenModelManager: () -> Unit) {
    androidx.compose.material3.Scaffold(
        topBar = {
            com.assistant.ui.components.ScreenTopBar(
                title = stringResource(R.string.setup_screen_title),
                onBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.setup_screen_intro), style = MaterialTheme.typography.bodyMedium)
            SetupPanel()
            androidx.compose.material3.TextButton(onClick = onOpenModelManager, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_choose_models))
            }
        }
    }
}
