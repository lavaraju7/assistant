package com.assistant.feature.practice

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeContent(
    uiState: PracticeUiState,
    /** Read lazily, inside [LiveAudioMeter] only (O7). */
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

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.practice_title),
                onBack = { if (needsLeaveGuard) showLeaveDialog = true else onNavigateBack() },
                actions = {
                    com.assistant.ui.components.PillChip(
                        text = stringResource(R.string.offline_badge),
                        containerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f),
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    )
                }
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
            Spacer(modifier = Modifier.height(4.dp))

            // Before recording, say plainly that there will be no transcript (U0 finding 2).
            if (uiState.speechModelMissing && uiState.recordingState == RecordingState.IDLE) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.practice_no_speech_model),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            // Error Banner
            if (uiState.errorMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = uiState.errorMessage?.asString().orEmpty(),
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

            // Permission Rationale Card
            if (uiState.showPermissionRationale && !uiState.hasAudioPermission) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.practice_permission_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.practice_permission_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onGrantPermission) {
                                Text(stringResource(R.string.practice_permission_grant))
                            }
                            OutlinedButton(onClick = onOpenSettings) {
                                Text(stringResource(R.string.practice_permission_settings))
                            }
                        }
                    }
                }
            }

            // Exercise chip and question card (M11 Task 8, SPEC.md S3). One prompt per drill (decision 33).
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.assistant.ui.components.PillChip(
                    text = uiState.selectedExercise.title,
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    contentColor = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.weight(1f))
                // A baseline task or a story telling is fixed: changing it would break its link.
                if (uiState.canChangeExercise) {
                    TextButton(onClick = { showExercisePicker = true }) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.practice_change_exercise))
                    }
                }
            }

            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    uiState.storyTitle?.let { title ->
                        Text(
                            text = stringResource(R.string.practice_story_label, title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Text(
                        text = uiState.selectedExercise.prompt,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = uiState.selectedExercise.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            // Main Active Recording Display (Timer & Visualizer)
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Status Pill
                    RecordingStatusPill(state = uiState.recordingState)

                    Spacer(modifier = Modifier.height(16.dp))

                    // Large Timer Display
                    val formattedElapsed = formatClock(uiState.elapsedSeconds * 1000L)
                    val targetSec = uiState.selectedExercise.targetDurationSec
                    val timerDisplay = if (targetSec != null) {
                        "$formattedElapsed / ${formatClock(targetSec * 1000L)}"
                    } else {
                        formattedElapsed
                    }

                    Text(
                        text = timerDisplay,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Target progress bar
                    if (targetSec != null && targetSec > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val progress = (uiState.elapsedSeconds.toFloat() / targetSec.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = if (progress >= 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Live Level Meter & Waveform
                    LiveAudioMeter(
                        recordingState = uiState.recordingState,
                        level = levelMeter
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Live coach nudge (P2.3)
                    LiveNudgeArea(
                        isRecording = uiState.recordingState == RecordingState.RECORDING ||
                            uiState.recordingState == RecordingState.PAUSED,
                        nudge = uiState.activeNudge,
                        vibrate = uiState.vibrateOnNudge,
                        needsVadModel = uiState.liveCoachNeedsVadModel
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Controls
                    RecordingControls(
                        state = uiState.recordingState,
                        onRecord = onRecord,
                        onPause = onPause,
                        onResume = onResume,
                        onStop = onStop,
                        onReset = onReset
                    )

                    // Stopped / Result info
                    if (uiState.recordingState == RecordingState.STOPPED) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.practice_recorded_summary,
                                    uiState.lastRecordingDurationMs / 1000L
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        PlaybackCard(
                            playbackState = uiState.playbackState,
                            onPlay = onPlayAudio,
                            onPause = onPauseAudio,
                            onSeek = onSeekAudio,
                            onStop = onStopAudio
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onAnalyzeRecording,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !uiState.isAnalyzing
                        ) {
                            if (uiState.isAnalyzing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.practice_analyzing))
                            } else {
                                Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.analytics_btn_view_analytics))
                            }
                        }

                        // Each step while it runs, and which one failed afterwards (PLAN.md U2b).
                        val stages = uiState.analysisStages
                        if (stages != null && (uiState.isAnalyzing || stages.failedStage != null)) {
                            Spacer(modifier = Modifier.height(16.dp))
                            com.assistant.ui.components.ProcessingStagesCard(
                                title = stringResource(R.string.stage_speech_title),
                                progress = stages
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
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

@Composable
fun RecordingStatusPill(state: RecordingState) {
    // Only the recording dot pulses; an idle screen must not redraw every frame.
    val pulseAlpha = if (state == RecordingState.RECORDING) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        animated
    } else {
        1f
    }

    val (bg, textColor, label, dotColor) = when (state) {
        RecordingState.RECORDING -> Quad(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            stringResource(R.string.practice_status_recording),
            Color.Red.copy(alpha = pulseAlpha)
        )
        RecordingState.PAUSED -> Quad(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            stringResource(R.string.practice_status_paused),
            MaterialTheme.colorScheme.tertiary
        )
        RecordingState.STOPPED -> Quad(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            stringResource(R.string.practice_status_stopped),
            MaterialTheme.colorScheme.secondary
        )
        RecordingState.IDLE, RecordingState.ERROR -> Quad(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            stringResource(R.string.practice_status_ready),
            MaterialTheme.colorScheme.outline
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun LiveAudioMeter(
    recordingState: RecordingState,
    level: () -> LevelMeterState
) {
    val (liveRmsDbfs, normalizedLevel, recentAmplitudes) = level()
    val isActive = recordingState == RecordingState.RECORDING || recordingState == RecordingState.PAUSED
    val animatedLevel by animateFloatAsState(
        targetValue = if (isActive) normalizedLevel else 0f,
        animationSpec = tween(durationMillis = 80),
        label = "levelAnim"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // dBFS Text Readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.practice_input_level),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (isActive && liveRmsDbfs > -90.0) {
                    String.format("%.1f dBFS", liveRmsDbfs)
                } else {
                    "-- dBFS"
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (liveRmsDbfs > -3.0) Color.Red else MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Level Meter Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.outlineVariant)
        ) {
            val barColor = when {
                liveRmsDbfs > -3.0 -> Color.Red
                liveRmsDbfs > -12.0 -> Color(0xFFF57F17) // Amber/Yellow
                else -> MaterialTheme.colorScheme.primary
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedLevel.coerceIn(0f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Live Waveform visualizer (30 bars)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val totalBars = 30
            val paddedAmplitudes = if (recentAmplitudes.size < totalBars) {
                List(totalBars - recentAmplitudes.size) { 0.05f } + recentAmplitudes
            } else {
                recentAmplitudes.takeLast(totalBars)
            }

            paddedAmplitudes.forEach { amp ->
                val barHeight = if (isActive) {
                    (44.dp * amp.coerceIn(0.05f, 1f)).coerceAtLeast(4.dp)
                } else {
                    4.dp
                }

                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(barHeight)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                )
            }
        }
    }
}

/**
 * Restart, record and done as round buttons (M11 Task 8, SPEC.md S3). Each keeps a short label
 * underneath for clarity and accessibility. The mockup's notes button has no existing feature, so
 * the right slot is Done (stop); no new feature is added.
 */
@Composable
fun RecordingControls(
    state: RecordingState,
    onRecord: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit
) {
    val canRestart = state == RecordingState.STOPPED || state == RecordingState.ERROR
    val canStop = state == RecordingState.RECORDING || state == RecordingState.PAUSED
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundControl(
            icon = Icons.Default.Refresh,
            label = stringResource(R.string.practice_btn_reset),
            enabled = canRestart,
            onClick = onReset,
            size = 56.dp
        )
        when (state) {
            RecordingState.RECORDING -> RoundControl(Icons.Default.Pause, stringResource(R.string.practice_btn_pause), true, onPause, 84.dp, primary = true)
            RecordingState.PAUSED -> RoundControl(Icons.Default.PlayArrow, stringResource(R.string.practice_btn_resume), true, onResume, 84.dp, primary = true)
            RecordingState.IDLE -> RoundControl(Icons.Default.Mic, stringResource(R.string.practice_btn_record), true, onRecord, 84.dp, primary = true)
            // After a recording, start again from the restart button so the take is not lost by accident.
            RecordingState.STOPPED, RecordingState.ERROR ->
                RoundControl(Icons.Default.Mic, stringResource(R.string.practice_btn_record), false, onRecord, 84.dp, primary = true)
        }
        RoundControl(
            icon = Icons.Default.Stop,
            label = stringResource(R.string.practice_btn_stop),
            enabled = canStop,
            onClick = onStop,
            size = 56.dp
        )
    }
}

@Composable
private fun RoundControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp,
    primary: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val container = when {
            !enabled -> MaterialTheme.colorScheme.surfaceVariant
            primary -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.secondaryContainer
        }
        val content = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            primary -> MaterialTheme.colorScheme.onPrimary
            else -> MaterialTheme.colorScheme.onSecondaryContainer
        }
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(size),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = container,
                contentColor = content,
                disabledContainerColor = container,
                disabledContentColor = content
            )
        ) {
            // The button is named by its label, and the visible label is not read a second time.
            Icon(icon, contentDescription = label, modifier = Modifier.size(size * 0.45f))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            modifier = Modifier.clearAndSetSemantics {},
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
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
            Button(onClick = onConsent) {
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
                    OutlinedCard(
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

    OutlinedCard(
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
                Button(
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
                OutlinedButton(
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

