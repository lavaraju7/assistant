package com.assistant.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.speech.DictationFit
import com.assistant.domain.speech.DictationText
import com.assistant.speech.DictationController
import com.assistant.speech.DictationState
import com.assistant.ui.asString

/**
 * A microphone button for a text field (CC12): tap, speak, tap again; the words are put into the
 * field and can be edited. [owner] names the field and must be unique on the screen. Put it in a
 * field's `trailingIcon`, or beside a field that is not an `OutlinedTextField`.
 */
@Composable
fun DictationMic(
    owner: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    fit: DictationFit = DictationFit.TEXT,
    enabled: Boolean = true
) {
    val viewModel: DictationViewModel = hiltViewModel(key = owner)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentText by rememberUpdatedState(text)
    val currentOnChange by rememberUpdatedState(onTextChange)
    var permissionDenied by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.toggle(owner) else permissionDenied = true
    }

    LaunchedEffect(viewModel, owner) {
        viewModel.dictated.collect { dictated ->
            if (dictated.owner == owner) {
                val spoken = DictationText.clean(dictated.text, fit)
                currentOnChange(DictationText.insert(currentText, spoken, fit))
            }
        }
    }
    // A field that leaves the screen (dialog closed, screen left) throws its recording away.
    DisposableEffect(viewModel, owner) { onDispose { viewModel.abandon(owner) } }

    val listening = (state as? DictationState.Listening)?.takeIf { it.owner == owner }
    LaunchedEffect(listening?.seconds) {
        if ((listening?.seconds ?: 0) >= DictationController.MAX_SECONDS) viewModel.finish(owner)
    }

    val transcribing = (state as? DictationState.Transcribing)?.owner == owner
    val busyElsewhere = state !is DictationState.Idle && listening == null && !transcribing &&
        (state as? DictationState.Failed)?.owner != owner

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        when {
            listening != null -> {
                Text(
                    text = formatClock(listening.seconds * 1000L),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
                IconButton(onClick = { viewModel.toggle(owner) }) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.dictation_stop),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            transcribing -> {
                // Whisper works after the recording stops, so say what the wait is (CC12).
                val writing = stringResource(R.string.dictation_transcribing)
                Text(
                    text = writing,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                IconButton(onClick = {}, enabled = false) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp).semantics { contentDescription = writing },
                        strokeWidth = 2.dp
                    )
                }
            }
            else -> IconButton(
                enabled = enabled && !busyElsewhere,
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.toggle(owner) else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            ) {
                Icon(Icons.Default.Mic, contentDescription = stringResource(R.string.dictation_start))
            }
        }
    }

    (state as? DictationState.Failed)?.takeIf { it.owner == owner }?.let { failed ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissError(owner) },
            title = { Text(stringResource(R.string.dictation_error_title)) },
            text = { Text(failed.message.asString()) },
            confirmButton = { TextButton(onClick = { viewModel.dismissError(owner) }) { Text(stringResource(R.string.btn_dismiss)) } }
        )
    }

    if (permissionDenied) {
        AlertDialog(
            onDismissRequest = { permissionDenied = false },
            title = { Text(stringResource(R.string.practice_permission_title)) },
            text = { Text(stringResource(R.string.dictation_permission_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    permissionDenied = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.fromParts("package", context.packageName, null))
                    )
                }) { Text(stringResource(R.string.practice_permission_settings)) }
            },
            dismissButton = { TextButton(onClick = { permissionDenied = false }) { Text(stringResource(R.string.btn_cancel)) } }
        )
    }
}
