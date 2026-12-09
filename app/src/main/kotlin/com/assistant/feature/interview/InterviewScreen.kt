package com.assistant.feature.interview

import com.assistant.ui.asString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.common.BehaviouralFramework
import androidx.compose.ui.res.stringResource
import com.assistant.R
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.ui.components.formatBand
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.interview.InterviewerStyle
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InterviewScreen(
    viewModel: InterviewViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToReport: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.updatePermissionStatus(isGranted)
        if (isGranted) viewModel.startRecording()
    }
    val requestPermission = { permissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.updatePermissionStatus(
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    if (uiState.showConsentDialog) {
        com.assistant.feature.practice.PracticeConsentDialog(
            onConsent = { viewModel.grantRecordingConsent(requestPermission) },
            onDismiss = { viewModel.dismissConsent() }
        )
    }

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = if (uiState.setupKind == InterviewSetupKind.LOOP) uiState.selectedLoop?.title ?: interviewModeTitle(uiState.mode) else interviewModeTitle(uiState.mode),
                brush = com.assistant.ui.theme.AssistantGradients.accent,
                onBack = onNavigateBack,
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(16.dp)
        ) {
            uiState.errorMessage?.let { error ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(error.asString(), color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.dismissError() }) { Text(stringResource(R.string.btn_dismiss)) }
                    }
                }
            }

            if (!uiState.hasChatModel) {
                Text(
                    stringResource(R.string.interview_no_chat_model_is_installed),
                    color = MaterialTheme.colorScheme.error
                )
                return@Scaffold
            }

            when (uiState.screenPhase) {
                InterviewScreenPhase.CONFIGURING -> ConfigureSection(uiState, viewModel)
                InterviewScreenPhase.STARTING -> LoadingSection(stringResource(R.string.interview_preparing_your_interview))
                InterviewScreenPhase.ASKING, InterviewScreenPhase.EVALUATING -> QuestionSection(uiState, viewModel, requestPermission)
                InterviewScreenPhase.COMPLETED -> CompletedSection(
                    sessionId = uiState.sessionId,
                    pendingStageEvaluations = uiState.pendingStageEvaluations,
                    onViewReport = { uiState.sessionId?.let(onNavigateToReport) },
                    onDone = onNavigateBack
                )
                InterviewScreenPhase.ERROR -> LoadingSection(uiState.errorMessage?.asString() ?: stringResource(R.string.interview_something_wrong))
            }
        }
    }
}

@Composable
private fun interviewModeTitle(mode: InterviewMode): String = when (mode) {
    InterviewMode.TECHNICAL -> stringResource(R.string.interview_technical_interview)
    InterviewMode.BEHAVIOURAL -> stringResource(R.string.interview_behavioural_interview)
    InterviewMode.SCENARIO -> stringResource(R.string.interview_scenario_interview)
}

@Composable
private fun LoadingSection(message: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigureSection(uiState: InterviewUiState, viewModel: InterviewViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(R.string.interview_setup_kind), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = uiState.setupKind == InterviewSetupKind.SINGLE,
                onClick = { viewModel.selectSetupKind(InterviewSetupKind.SINGLE) },
                label = { Text(stringResource(R.string.interview_setup_single)) }
            )
            FilterChip(
                selected = uiState.setupKind == InterviewSetupKind.LOOP,
                onClick = { viewModel.selectSetupKind(InterviewSetupKind.LOOP) },
                label = { Text(stringResource(R.string.interview_setup_loop)) }
            )
        }

        if (uiState.setupKind == InterviewSetupKind.LOOP) {
            Text(stringResource(R.string.interview_loop_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            uiState.loops.forEach { loop ->
                val selected = loop.id == uiState.selectedLoopId
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.selectLoop(loop.id) },
                    border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else CardDefaults.outlinedCardBorder()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(loop.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(loop.description, style = MaterialTheme.typography.bodySmall)
                        Text(
                            stringResource(R.string.interview_loop_summary, loop.stages.size, loop.questionCount, loop.estimatedMinutes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            loop.stages.joinToString(" → ") { it.title },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            Text(stringResource(R.string.interview_mode), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InterviewMode.entries.forEach { mode ->
                    FilterChip(
                        selected = uiState.mode == mode,
                        onClick = { viewModel.selectMode(mode) },
                        label = { Text(interviewModeTitle(mode).removeSuffix(" Interview")) }
                    )
                }
            }

            Text(stringResource(R.string.interview_coaching_pack), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (uiState.availablePacks.isEmpty()) {
                Text(stringResource(R.string.interview_no_packs_available_for_this), color = MaterialTheme.colorScheme.error)
            } else {
                PackDropdown(uiState.availablePacks, uiState.selectedPackId, onSelected = viewModel::selectPack)
            }
        }

        StylePicker(uiState.style, viewModel::selectStyle)

        val isLoop = uiState.setupKind == InterviewSetupKind.LOOP
        OutlinedTextField(
            value = uiState.topic,
            onValueChange = viewModel::updateTopic,
            label = { Text(if (isLoop) stringResource(R.string.interview_loop_focus) else stringResource(R.string.interview_topic)) },
            placeholder = { Text(if (isLoop) stringResource(R.string.interview_loop_focus_placeholder) else topicPlaceholder(uiState.mode)) },
            modifier = Modifier.fillMaxWidth()
        )
        if (uiState.topicSuggestions.isNotEmpty()) {
            Text(
                stringResource(R.string.interview_topic_suggestions),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(uiState.topicSuggestions.size) { i ->
                    val suggestion = uiState.topicSuggestions[i]
                    val level = suggestion.level
                    val label = if (suggestion.isWeak && level != null) {
                        stringResource(R.string.interview_topic_weak, suggestion.topic, formatBand(level))
                    } else {
                        suggestion.topic
                    }
                    FilterChip(
                        selected = uiState.topic.equals(suggestion.topic, ignoreCase = true),
                        onClick = { viewModel.updateTopic(suggestion.topic) },
                        label = { Text(label) }
                    )
                }
            }
        }

        Text(stringResource(R.string.interview_difficulty), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InterviewDifficulty.entries.forEach { difficulty ->
                FilterChip(
                    selected = uiState.difficulty == difficulty,
                    onClick = { viewModel.selectDifficulty(difficulty) },
                    label = { Text(difficulty.name.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        if (uiState.setupKind == InterviewSetupKind.SINGLE && uiState.mode == InterviewMode.BEHAVIOURAL) {
            Text(stringResource(R.string.interview_framework), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BehaviouralFramework.entries.forEach { framework ->
                    FilterChip(
                        selected = uiState.framework == framework,
                        onClick = { viewModel.selectFramework(framework) },
                        label = { Text(framework.name) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(stringResource(R.string.interview_challenge_mode), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.interview_counter_questions_on_assumptions_and), style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = uiState.challengeModeEnabled, onCheckedChange = viewModel::toggleChallengeMode)
        }

        if (uiState.hasLibraryDocuments) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(stringResource(R.string.interview_use_my_library), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.interview_ground_questions_in_your_imported), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = uiState.useLibrary, onCheckedChange = viewModel::toggleUseLibrary)
            }
        }

        if (uiState.voiceAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.interview_live_coach), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.interview_live_coach_desc), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = uiState.liveCoachInInterviews, onCheckedChange = viewModel::toggleLiveCoachInInterviews)
            }
        }

        if (!isLoop) {
            Text(stringResource(R.string.interview_number_of_questions, uiState.targetQuestionCount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 5, 8).forEach { count ->
                    FilterChip(
                        selected = uiState.targetQuestionCount == count,
                        onClick = { viewModel.selectTargetQuestionCount(count) },
                        label = { Text("$count") }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { viewModel.startInterview() },
            enabled = uiState.canStart,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(if (isLoop) R.string.interview_start_loop else R.string.interview_start))
        }
    }
}

private val STYLE_OPTIONS: List<Triple<InterviewerStyle?, Int, Int>> = listOf(
    Triple(null, R.string.interview_style_standard, R.string.interview_style_standard_desc),
    Triple(InterviewerStyle.STRICT_INTERVIEWER, R.string.interview_style_strict, R.string.interview_style_strict_desc),
    Triple(InterviewerStyle.PATIENT_MENTOR, R.string.interview_style_mentor, R.string.interview_style_mentor_desc),
    Triple(InterviewerStyle.TECHNICAL_REVIEWER, R.string.interview_style_reviewer, R.string.interview_style_reviewer_desc),
    Triple(InterviewerStyle.COMMUNICATION_COACH, R.string.interview_style_communication, R.string.interview_style_communication_desc),
    Triple(InterviewerStyle.PRESENTATION_COACH, R.string.interview_style_presentation, R.string.interview_style_presentation_desc)
)

@Composable
private fun StylePicker(selected: InterviewerStyle?, onSelected: (InterviewerStyle?) -> Unit) {
    Text(stringResource(R.string.interview_style_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(STYLE_OPTIONS.size) { i ->
            val (style, label, _) = STYLE_OPTIONS[i]
            FilterChip(selected = selected == style, onClick = { onSelected(style) }, label = { Text(stringResource(label)) })
        }
    }
    val description = STYLE_OPTIONS.first { it.first == selected }.third
    Text(stringResource(description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun topicPlaceholder(mode: InterviewMode): String = when (mode) {
    InterviewMode.TECHNICAL -> "e.g. databases, distributed systems, REST APIs"
    InterviewMode.BEHAVIOURAL -> "e.g. a time you owned a difficult decision"
    InterviewMode.SCENARIO -> "e.g. designing a rate limiter under load"
}

@Composable
private fun PackDropdown(packs: List<CoachingPack>, selectedId: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = packs.firstOrNull { it.id == selectedId }?.name ?: ""

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth().clickable { expanded = true }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(selectedName.ifBlank { stringResource(R.string.interview_select_a_pack) })
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            packs.forEach { pack ->
                DropdownMenuItem(
                    text = { Text(pack.name) },
                    onClick = { onSelected(pack.id); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun QuestionSection(uiState: InterviewUiState, viewModel: InterviewViewModel, onRequestPermission: () -> Unit) {
    val asking = uiState.screenPhase == InterviewScreenPhase.ASKING && uiState.voiceState == VoiceState.IDLE
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val stage = uiState.stage
        if (stage != null) {
            LinearProgressIndicator(
                progress = { stage.number.toFloat() / stage.count.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.interview_stage_progress, stage.number, stage.count, stage.title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                stringResource(R.string.interview_stage_question, stage.questionNumber, stage.questionCount),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        } else {
            LinearProgressIndicator(
                progress = { uiState.currentQuestionNumber.toFloat() / uiState.targetQuestionCount.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.interview_question_progress, uiState.currentQuestionNumber, uiState.targetQuestionCount),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
            )
        }
        if (uiState.pendingStageEvaluations > 0) {
            Text(
                stringResource(R.string.interview_background_scoring, uiState.pendingStageEvaluations),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    uiState.currentQuestionText,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (uiState.ttsAvailable) {
                    IconButton(
                        onClick = { viewModel.speakCurrentQuestion() },
                        enabled = !uiState.isSpeaking
                    ) {
                        Icon(
                            if (uiState.isSpeaking) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                            contentDescription = if (uiState.isSpeaking) stringResource(R.string.interview_reading_question_aloud) else stringResource(R.string.interview_read_question_aloud)
                        )
                    }
                }
            }
        }

        uiState.hintText?.let { hint ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(R.string.interview_hint_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(hint, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (uiState.hintAvailable) {
            TextButton(onClick = { viewModel.requestHint() }, enabled = asking && !uiState.isRequestingHint) {
                Text(stringResource(R.string.interview_hint_button))
            }
        }

        Spacer(Modifier.height(16.dp))

        when (uiState.stageKind) {
            com.assistant.domain.interview.StageKind.SYSTEM_DESIGN -> {
                com.assistant.domain.interview.SystemDesignOutline.SECTIONS.forEach { section ->
                    OutlinedTextField(
                        value = uiState.outlineInputs[section].orEmpty(),
                        onValueChange = { viewModel.updateOutlineSection(section, it) },
                        label = { Text(section) },
                        enabled = asking,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                }
                AnswerField(uiState, viewModel, stringResource(R.string.interview_design_notes_label), asking)
            }
            com.assistant.domain.interview.StageKind.CODING -> {
                AnswerField(uiState, viewModel, stringResource(R.string.interview_discussion_label), asking)
                OutlinedTextField(
                    value = uiState.codeInput,
                    onValueChange = viewModel::updateCodeInput,
                    label = { Text(stringResource(R.string.interview_code_label)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    enabled = asking,
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
            else -> AnswerField(uiState, viewModel, stringResource(R.string.interview_answer_label), asking)
        }

        if (uiState.answerRecordingId != null) {
            Text(
                stringResource(R.string.interview_transcript_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        com.assistant.feature.practice.LiveNudgeArea(
            isRecording = uiState.voiceState == VoiceState.RECORDING,
            nudge = uiState.activeNudge,
            vibrate = false,
            needsVadModel = false
        )

        Spacer(Modifier.height(16.dp))

        if (uiState.screenPhase == InterviewScreenPhase.EVALUATING || uiState.voiceState == VoiceState.TRANSCRIBING) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.height(20.dp).width(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(uiState.statusMessage?.asString() ?: stringResource(R.string.interview_working))
            }
        } else {
            if (uiState.voiceAvailable) {
                if (uiState.voiceState == VoiceState.RECORDING) {
                    Button(onClick = { viewModel.stopRecordingAndTranscribe() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.interview_stop_recording, uiState.recordingSeconds.toInt()))
                    }
                } else {
                    OutlinedButton(onClick = { viewModel.onAnswerAloudTapped(onRequestPermission) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.interview_answer_aloud))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { viewModel.submitAnswer() },
                    enabled = asking && uiState.composedAnswer.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.interview_submit))
                }
                OutlinedButton(onClick = { viewModel.endInterviewEarly() }, enabled = uiState.voiceState == VoiceState.IDLE) {
                    Text(stringResource(R.string.interview_end_early))
                }
            }
        }
    }
}

@Composable
private fun AnswerField(uiState: InterviewUiState, viewModel: InterviewViewModel, label: String, enabled: Boolean) {
    OutlinedTextField(
        value = uiState.answerInput,
        onValueChange = viewModel::updateAnswerInput,
        label = { Text(label) },
        enabled = enabled,
        minLines = 3,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CompletedSection(sessionId: String?, pendingStageEvaluations: Int, onViewReport: () -> Unit, onDone: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.height(48.dp).width(48.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.interview_complete), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (pendingStageEvaluations > 0) {
            // The report waits for the last stage's scores (decision 68).
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator()
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.interview_background_scoring, pendingStageEvaluations), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onViewReport, enabled = sessionId != null && pendingStageEvaluations == 0, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.interview_view_report))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onDone) { Text(stringResource(R.string.interview_back_home)) }
    }
}
