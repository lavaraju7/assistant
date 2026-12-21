package com.assistant.feature.practice

import com.assistant.ui.components.FlatCard
import com.assistant.ui.asString
import com.assistant.ui.components.formatClock
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledIconButton
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.assistant.R
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.ui.components.readableContentWidth
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import com.assistant.ui.components.CardTint
import com.assistant.ui.components.Evidence
import com.assistant.ui.components.EvidenceLabel
import com.assistant.ui.components.MicActivityDot
import com.assistant.ui.components.Overline
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.RecState
import com.assistant.ui.components.RecordingControls
import com.assistant.ui.components.SecondaryButton
import com.assistant.ui.components.VCard
import com.assistant.ui.components.Waveform
import com.assistant.ui.components.formatClock
import com.assistant.ui.components.rememberAnimationsEnabled
import com.assistant.ui.theme.MetricTextStyle
import com.assistant.ui.theme.VaagmiTokens
import androidx.compose.foundation.layout.fillMaxHeight
import com.assistant.ui.components.VButton
import com.assistant.ui.components.VOutlinedButton

@Composable
fun PracticeScreen(
    viewModel: PracticeViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToAnalytics: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Held as State and read only inside the meter, so frame-rate updates redraw just the meter (O7).
    val levelMeter = viewModel.levelMeter.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Audio recording permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.updatePermissionStatus(isGranted)
        if (isGranted) {
            viewModel.startRecording()
        }
    }

    // The recording notification (PLAN.md U2e-3). Asked when a recording is about to start, with
    // the reason in the consent text; recording works whatever the answer. After two refusals
    // Android stops showing the question and this returns at once.
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onRecordTapped(onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) })
    }

    // Sync initial permission state
    LaunchedEffect(Unit) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissionStatus(hasPermission)
    }

    PracticeContent(
        uiState = uiState,
        levelMeter = { levelMeter.value },
        onNavigateBack = onNavigateBack,
        onRecord = {
            val needsNotificationPermission = android.os.Build.VERSION.SDK_INT >= 33 &&
                uiState.hasConsent && uiState.hasAudioPermission &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needsNotificationPermission) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.onRecordTapped(
                    onRequestPermission = {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                )
            }
        },
        onPause = { viewModel.pauseRecording() },
        onResume = { viewModel.resumeRecording() },
        onStop = { viewModel.stopRecording() },
        onReset = { viewModel.requestRetake() },
        onLeave = { viewModel.leave() },
        onConfirmRetake = { viewModel.confirmRetake() },
        onCancelRetake = { viewModel.cancelRetake() },
        onSelectExercise = { viewModel.selectExercise(it) },
        onConsent = {
            viewModel.grantConsent(
                andStartRecording = true,
                onRequestPermission = {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            )
        },
        onDismissConsent = { viewModel.dismissConsent() },
        onGrantPermission = {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onOpenSettings = {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            context.startActivity(intent)
        },
        onDismissError = { viewModel.dismissError() },
        onPlayAudio = { viewModel.playAudio() },
        onPauseAudio = { viewModel.pauseAudio() },
        onSeekAudio = { viewModel.seekAudio(it) },
        onStopAudio = { viewModel.stopAudio() },
        onAnalyzeRecording = { viewModel.analyzeRecording(onNavigateToAnalytics) },
        onFocusModeChange = { viewModel.setFocusMode(it) },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeContent(
    uiState: PracticeUiState,
    /** Read lazily, inside [LiveWaveform] only (O7). */
    levelMeter: () -> LevelMeterState = { LevelMeterState() },
    onNavigateBack: () -> Unit,
    onRecord: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit,
    onSelectExercise: (PracticeExercise) -> Unit,
    onConsent: () -> Unit,
    onDismissConsent: () -> Unit,
    onGrantPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit,
    onPlayAudio: () -> Unit = {},
    onPauseAudio: () -> Unit = {},
    onSeekAudio: (Long) -> Unit = {},
    onStopAudio: () -> Unit = {},
    onAnalyzeRecording: () -> Unit = {},
    onConfirmRetake: () -> Unit = {},
    onCancelRetake: () -> Unit = {},
    onLeave: () -> Unit = {},
    onFocusModeChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Leaving mid-recording, or with a take not yet analysed, asks first (PLAN.md U2e-2).
    val recording = uiState.recordingState == RecordingState.RECORDING || uiState.recordingState == RecordingState.PAUSED
    val unanalysedTake = uiState.recordingState == RecordingState.STOPPED && uiState.lastRecordingUri != null &&
        uiState.analyzedRecordingId == null && !uiState.isAnalyzing
    val needsLeaveGuard = recording || unanalysedTake
    var showLeaveDialog by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = needsLeaveGuard) { showLeaveDialog = true }
    if (showLeaveDialog && needsLeaveGuard) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(stringResource(if (recording) R.string.practice_leave_recording_title else R.string.practice_leave_take_title)) },
            text = { Text(stringResource(if (recording) R.string.practice_leave_recording_body else R.string.practice_leave_take_body)) },
            confirmButton = {
                TextButton(onClick = { showLeaveDialog = false; onLeave(); onNavigateBack() }) {
                    Text(stringResource(R.string.practice_leave_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) { Text(stringResource(R.string.practice_leave_stay)) }
            }
        )
    }
    if (uiState.confirmRetake) {
        AlertDialog(
            onDismissRequest = onCancelRetake,
            title = { Text(stringResource(R.string.practice_retake_title)) },
            text = { Text(stringResource(R.string.practice_retake_body)) },
            confirmButton = {
                TextButton(onClick = onConfirmRetake) {
                    Text(stringResource(R.string.practice_retake_discard), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRetake) { Text(stringResource(R.string.practice_retake_keep)) }
            }
        )
    }
    var showExercisePicker by remember { mutableStateOf(false) }
    var showNextInfo by remember { mutableStateOf(false) }

    // Window width decides the layout (DESIGN-SPEC.md 2.5): a side panel from 600 dp, unless focus mode hides it.
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val expanded = configuration.screenWidthDp >= 600
    val landscapePhone = !expanded && configuration.screenHeightDp < 480
    val showSidePanel = expanded && !uiState.focusMode
    val recState = uiState.recState

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.practice_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = { if (needsLeaveGuard) showLeaveDialog = true else onNavigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.components_back))
                    }
                },
                actions = {
                    // The side panel's text is behind an "i" whenever the panel itself is not shown.
                    if (!showSidePanel) {
                        IconButton(onClick = { showNextInfo = true }) {
                            Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.rec_next_title))
                        }
                    }
                    FocusModeToggle(on = uiState.focusMode, onChange = onFocusModeChange)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = VaagmiTokens.Space4),
            horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space6)
        ) {
            Column(Modifier.weight(if (showSidePanel) 0.65f else 1f).fillMaxHeight()) {
                val controls: @Composable (Boolean) -> Unit = { vertical ->
                    // Stopped shows only its "Saved" label: no control, the take is handled above.
                    if (recState != null) {
                        RecordingControls(
                            state = recState,
                            onStart = onRecord,
                            onStop = onStop,
                            onPause = onPause,
                            onResume = onResume,
                            vertical = vertical,
                            modifier = Modifier.padding(vertical = VaagmiTokens.Space4)
                        )
                    }
                }
                if (landscapePhone) {
                    // A landscape phone keeps the controls in a column on the right (DESIGN-SPEC.md 6.3).
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        RecordingMain(
                            uiState = uiState,
                            levelMeter = levelMeter,
                            collapsiblePrompt = true,
                            onShowExercisePicker = { showExercisePicker = true },
                            onGrantPermission = onGrantPermission,
                            onOpenSettings = onOpenSettings,
                            onDismissError = onDismissError,
                            onPlayAudio = onPlayAudio,
                            onPauseAudio = onPauseAudio,
                            onSeekAudio = onSeekAudio,
                            onStopAudio = onStopAudio,
                            onAnalyzeRecording = onAnalyzeRecording,
                            onReset = onReset,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        controls(true)
                    }
                } else {
                    RecordingMain(
                        uiState = uiState,
                        levelMeter = levelMeter,
                        collapsiblePrompt = !expanded,
                        onShowExercisePicker = { showExercisePicker = true },
                        onGrantPermission = onGrantPermission,
                        onOpenSettings = onOpenSettings,
                        onDismissError = onDismissError,
                        onPlayAudio = onPlayAudio,
                        onPauseAudio = onPauseAudio,
                        onSeekAudio = onSeekAudio,
                        onStopAudio = onStopAudio,
                        onAnalyzeRecording = onAnalyzeRecording,
                        onReset = onReset,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    // Pinned below the scrolling part, centred, within reach of a thumb; a nudge never covers them.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { controls(false) }
                }
            }
            if (showSidePanel) {
                WhatHappensNextPanel(
                    modifier = Modifier
                        .weight(0.35f)
                        .padding(top = VaagmiTokens.Space4)
                )
            }
        }
    }

    if (showNextInfo) {
        AlertDialog(
            onDismissRequest = { showNextInfo = false },
            title = { Text(stringResource(R.string.rec_next_title)) },
            text = { WhatHappensNextText() },
            confirmButton = { TextButton(onClick = { showNextInfo = false }) { Text(stringResource(R.string.rec_close)) } }
        )
    }

    // Consent Dialog
    if (uiState.showConsentDialog) {
        PracticeConsentDialog(
            onConsent = onConsent,
            onDismiss = onDismissConsent
        )
    }

    // Exercise Picker Dialog
    if (showExercisePicker) {
        ExercisePickerDialog(
            exercises = uiState.exercises,
            selectedExercise = uiState.selectedExercise,
            onSelect = {
                onSelectExercise(it)
                showExercisePicker = false
            },
            onDismiss = { showExercisePicker = false }
        )
    }
}

/** Test tag of the focus-mode switch in the header. */
const val FOCUS_MODE_TOGGLE_TAG = "focus_mode_toggle"

/** The header switch for focus mode (DESIGN-SPEC.md 6.3), announced as a switch with its state. */
@Composable
private fun FocusModeToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.rec_focus_mode)
    val stateText = stringResource(if (on) R.string.rec_focus_on else R.string.rec_focus_off)
    IconToggleButton(
        checked = on,
        onCheckedChange = onChange,
        modifier = Modifier
            .testTag(FOCUS_MODE_TOGGLE_TAG)
            .semantics { stateDescription = stateText }
    ) {
        Icon(
            if (on) Icons.Filled.CenterFocusStrong else Icons.Outlined.CenterFocusWeak,
            contentDescription = label,
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Everything above the controls, in the order of DESIGN-SPEC.md 6.3: prompt and focus, timer and
 * mic indicator, waveform, the coaching slot; after a stop, the saved take and what to do with it.
 */
@Composable
private fun RecordingMain(
    uiState: PracticeUiState,
    levelMeter: () -> LevelMeterState,
    collapsiblePrompt: Boolean,
    onShowExercisePicker: () -> Unit,
    onGrantPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit,
    onPlayAudio: () -> Unit,
    onPauseAudio: () -> Unit,
    onSeekAudio: (Long) -> Unit,
    onStopAudio: () -> Unit,
    onAnalyzeRecording: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val recState = uiState.recState
    val takeUnderWay = recState == RecState.RECORDING || recState == RecState.PAUSED || recState == RecState.STOPPING
    Column(
        modifier = modifier
            .readableContentWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = VaagmiTokens.Space2, bottom = VaagmiTokens.Space4),
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)
    ) {
        // Before recording, say plainly that there will be no transcript (U0 finding 2).
        if (uiState.speechModelMissing && uiState.recordingState == RecordingState.IDLE) {
            VCard(Modifier.fillMaxWidth(), compact = true) {
                Text(stringResource(R.string.practice_no_speech_model), style = MaterialTheme.typography.bodyMedium)
            }
        }

        // Errors keep the status palette (DESIGN-SPEC.md section 8).
        if (uiState.errorMessage != null) {
            FlatCard(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(VaagmiTokens.Space4),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(VaagmiTokens.Space3))
                    Text(
                        text = uiState.errorMessage.asString(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissError) {
                        Text(stringResource(R.string.btn_dismiss), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (uiState.showPermissionRationale && !uiState.hasAudioPermission) {
            VCard(Modifier.fillMaxWidth(), tint = CardTint.TEAL) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Mic, contentDescription = null)
                    Spacer(modifier = Modifier.width(VaagmiTokens.Space2))
                    Text(stringResource(R.string.practice_permission_title), style = MaterialTheme.typography.titleMedium)
                }
                Text(stringResource(R.string.practice_permission_desc), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
                    PrimaryButton(stringResource(R.string.practice_permission_grant), onGrantPermission)
                    SecondaryButton(stringResource(R.string.practice_permission_settings), onOpenSettings)
                }
            }
        }

        // 1. Prompt and focus. One prompt per drill (decision 33).
        PromptCard(
            uiState = uiState,
            collapsible = collapsiblePrompt && takeUnderWay,
            onShowExercisePicker = onShowExercisePicker
        )

        if (recState != null && recState != RecState.STOPPED) {
            // 2. Timer and mic indicator.
            RecordingTimer(uiState = uiState, recState = recState)
            // 3. Waveform. Read at frame rate inside its own composable only (O7).
            LiveWaveform(recState = recState, level = levelMeter)
            // 4. The coaching slot, quieter than the controls; none in focus mode.
            if (!uiState.focusMode) {
                LiveNudgeArea(
                    isRecording = recState == RecState.RECORDING || recState == RecState.PAUSED,
                    nudge = uiState.activeNudge,
                    vibrate = uiState.vibrateOnNudge,
                    needsVadModel = uiState.liveCoachNeedsVadModel
                )
            }
        }

        if (uiState.recordingState == RecordingState.STOPPED) {
            VCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(VaagmiTokens.IconInline)
                    )
                    Spacer(modifier = Modifier.width(VaagmiTokens.Space2))
                    Text(
                        text = stringResource(R.string.practice_recorded_summary, uiState.lastRecordingDurationMs / 1000L),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                PlaybackCard(
                    playbackState = uiState.playbackState,
                    onPlay = onPlayAudio,
                    onPause = onPauseAudio,
                    onSeek = onSeekAudio,
                    onStop = onStopAudio
                )
                PrimaryButton(
                    text = stringResource(if (uiState.isAnalyzing) R.string.practice_analyzing else R.string.analytics_btn_view_analytics),
                    onClick = onAnalyzeRecording,
                    icon = Icons.Default.Speed,
                    busy = uiState.isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                )
                SecondaryButton(
                    text = stringResource(R.string.practice_btn_reset),
                    onClick = onReset,
                    icon = Icons.Default.Refresh,
                    enabled = !uiState.isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                )
                // Each step while it runs, and which one failed afterwards (PLAN.md U2b).
                val stages = uiState.analysisStages
                if (stages != null && (uiState.isAnalyzing || stages.failedStage != null)) {
                    com.assistant.ui.components.ProcessingStagesCard(
                        title = stringResource(R.string.stage_speech_title),
                        progress = stages
                    )
                }
            }
        }

        // After an error there is no take: start again from here.
        if (uiState.recordingState == RecordingState.ERROR) {
            SecondaryButton(
                text = stringResource(R.string.practice_btn_reset),
                onClick = onReset,
                icon = Icons.Default.Refresh,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** The exercise, its prompt and its focus line. Once a take is under way on a phone, the prompt folds to one line. */
@Composable
private fun PromptCard(
    uiState: PracticeUiState,
    collapsible: Boolean,
    onShowExercisePicker: () -> Unit
) {
    var expandedPrompt by rememberSaveable { mutableStateOf(false) }
    val folded = collapsible && !expandedPrompt
    VCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Overline(
                text = uiState.storyTitle?.let { stringResource(R.string.practice_story_label, it) }
                    ?: uiState.topic?.let { stringResource(R.string.practice_topic_label, it) }
                    ?: uiState.selectedExercise.title,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            // A baseline task or a story telling is fixed: changing it would break its link.
            if (uiState.canChangeExercise) {
                TextButton(onClick = onShowExercisePicker) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(VaagmiTokens.IconSmall))
                    Spacer(modifier = Modifier.width(VaagmiTokens.Space1))
                    Text(stringResource(R.string.practice_change_exercise), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = uiState.selectedExercise.prompt,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = if (folded) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (collapsible) {
                IconButton(onClick = { expandedPrompt = !expandedPrompt }) {
                    Icon(
                        if (folded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                        contentDescription = stringResource(if (folded) R.string.rec_prompt_more else R.string.rec_prompt_less)
                    )
                }
            }
        }
        if (!folded) {
            Text(
                text = uiState.selectedExercise.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The timer, with the mic dot while the microphone is open. Paused: Stone, and blinking when animations are on. */
@Composable
private fun RecordingTimer(uiState: PracticeUiState, recState: RecState) {
    val formattedElapsed = formatClock(uiState.elapsedSeconds * 1000L)
    val targetSec = uiState.selectedExercise.targetDurationSec
    val timerDisplay = if (targetSec != null) "$formattedElapsed / ${formatClock(targetSec * 1000L)}" else formattedElapsed
    val paused = recState == RecState.PAUSED
    val animations = rememberAnimationsEnabled()
    val alpha = if (paused && animations) {
        val blink = rememberInfiniteTransition(label = "pausedBlink")
        val value by blink.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "pausedAlpha"
        )
        value
    } else {
        1f
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
            MicActivityDot(active = recState == RecState.RECORDING)
            Text(
                text = timerDisplay,
                style = MetricTextStyle.copy(fontSize = 40.sp, lineHeight = 48.sp),
                color = if (paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.alpha(alpha)
            )
        }
        if (targetSec != null && targetSec > 0) {
            val progress = (uiState.elapsedSeconds.toFloat() / targetSec.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(VaagmiTokens.StepTrack)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }
    }
}

private const val WAVEFORM_BARS = 30

/**
 * The waveform: a flat line when ready, live bars while recording, frozen with "Paused" over it
 * when paused. With animations off it stays still while recording, and the mic dot shows the
 * microphone is open.
 */
@Composable
private fun LiveWaveform(recState: RecState, level: () -> LevelMeterState) {
    val animations = rememberAnimationsEnabled()
    val levels = when {
        recState == RecState.READY -> List(WAVEFORM_BARS) { 0f }
        recState == RecState.RECORDING && !animations -> List(WAVEFORM_BARS) { 0.3f }
        else -> {
            val recent = level().recentAmplitudes
            if (recent.size < WAVEFORM_BARS) List(WAVEFORM_BARS - recent.size) { 0f } + recent else recent.takeLast(WAVEFORM_BARS)
        }
    }
    Waveform(levels = levels, paused = recState == RecState.PAUSED)
}

/** The side panel on a tablet (DESIGN-SPEC.md 6.3): what happens after the recording. */
@Composable
private fun WhatHappensNextPanel(modifier: Modifier = Modifier) {
    VCard(modifier, tint = CardTint.TEAL) {
        Text(
            stringResource(R.string.rec_next_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        WhatHappensNextText()
    }
}

@Composable
private fun WhatHappensNextText() {
    Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
        EvidenceLabel(Evidence.Measured(com.assistant.domain.speech.metrics.MetricConfidence.HIGH))
        Text(stringResource(R.string.rec_next_measured), style = MaterialTheme.typography.bodyMedium)
        EvidenceLabel(Evidence.AiOpinion())
        Text(stringResource(R.string.rec_next_ai), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.rec_next_kept), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun PracticeConsentDialog(
    onConsent: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Default.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.practice_consent_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Text(
                text = stringResource(R.string.practice_consent_message),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            VButton(onClick = onConsent) {
                Text(stringResource(R.string.practice_consent_agree))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.practice_consent_dismiss))
            }
        }
    )
}

@Composable
fun ExercisePickerDialog(
    exercises: List<PracticeExercise>,
    selectedExercise: PracticeExercise,
    onSelect: (PracticeExercise) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.practice_select_exercise_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(exercises) { exercise ->
                    val isSelected = exercise.id == selectedExercise.id
                    FlatCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(exercise) },
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = exercise.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (exercise.targetDurationSec != null) {
                                    Text(
                                        text = "${exercise.targetDurationSec}s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = exercise.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
fun PlaybackCard(
    playbackState: PlaybackState,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderPosition by remember { mutableFloatStateOf(0f) }

    val currentPosition = if (isDraggingSlider) {
        sliderPosition.toLong()
    } else {
        playbackState.currentPositionMs
    }
    val totalDuration = playbackState.durationMs.coerceAtLeast(1L)
    val sliderValue = currentPosition.toFloat().coerceIn(0f, totalDuration.toFloat())

    FlatCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.playback_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                // Playback status badge
                val statusText = when (playbackState.status) {
                    PlaybackStatus.PLAYING -> stringResource(R.string.playback_status_playing)
                    PlaybackStatus.PAUSED -> stringResource(R.string.playback_status_paused)
                    PlaybackStatus.COMPLETED -> stringResource(R.string.playback_status_completed)
                    PlaybackStatus.PREPARING -> stringResource(R.string.practice_preparing)
                    PlaybackStatus.ERROR -> stringResource(R.string.chat_error)
                    PlaybackStatus.IDLE -> stringResource(R.string.playback_status_idle)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (playbackState.status) {
                        PlaybackStatus.PLAYING -> MaterialTheme.colorScheme.primary
                        PlaybackStatus.ERROR -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Slider
            Slider(
                value = sliderValue,
                onValueChange = { newValue ->
                    isDraggingSlider = true
                    sliderPosition = newValue
                },
                onValueChangeFinished = {
                    isDraggingSlider = false
                    onSeek(sliderPosition.toLong())
                },
                valueRange = 0f..totalDuration.toFloat(),
                modifier = Modifier.fillMaxWidth()
            )

            // Timestamps: Current / Total
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatClock(currentPosition),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatClock(totalDuration),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Play / Pause / Stop controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Play / Pause button
                val isPlaying = playbackState.status == PlaybackStatus.PLAYING
                VButton(
                    onClick = {
                        if (isPlaying) onPause() else onPlay()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) R.string.playback_btn_pause else R.string.playback_btn_play),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (isPlaying) R.string.playback_btn_pause else R.string.playback_btn_play),
                        fontWeight = FontWeight.Bold
                    )
                }

                // Stop button
                VOutlinedButton(
                    onClick = onStop,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.playback_btn_stop),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.playback_btn_stop))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Security note
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.playback_security_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

