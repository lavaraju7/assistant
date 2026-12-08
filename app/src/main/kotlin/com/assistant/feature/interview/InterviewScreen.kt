package com.assistant.feature.interview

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.interview.BehaviouralFramework
import androidx.compose.ui.res.stringResource
import com.assistant.R
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.ui.components.formatBand
import com.assistant.domain.interview.InterviewMode
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InterviewScreen(
    viewModel: InterviewViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToReport: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = interviewModeTitle(uiState.mode),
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
                        Text(error, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.dismissError() }) { Text("Dismiss") }
                    }
                }
            }

            if (!uiState.hasChatModel) {
                Text(
                    "No chat model is installed yet. Install one from Models before starting an interview.",
                    color = MaterialTheme.colorScheme.error
                )
                return@Scaffold
            }

            when (uiState.screenPhase) {
                InterviewScreenPhase.CONFIGURING -> ConfigureSection(uiState, viewModel)
                InterviewScreenPhase.STARTING -> LoadingSection("Preparing your interview...")
                InterviewScreenPhase.ASKING, InterviewScreenPhase.EVALUATING -> QuestionSection(uiState, viewModel)
                InterviewScreenPhase.COMPLETED -> CompletedSection(
                    sessionId = uiState.sessionId,
                    onViewReport = { uiState.sessionId?.let(onNavigateToReport) },
                    onDone = onNavigateBack
                )
                InterviewScreenPhase.ERROR -> LoadingSection(uiState.errorMessage ?: "Something went wrong")
            }
        }
    }
}

private fun interviewModeTitle(mode: InterviewMode): String = when (mode) {
    InterviewMode.TECHNICAL -> "Technical Interview"
    InterviewMode.BEHAVIOURAL -> "Behavioural Interview"
    InterviewMode.SCENARIO -> "Scenario Interview"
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
        Text("Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InterviewMode.entries.forEach { mode ->
                FilterChip(
                    selected = uiState.mode == mode,
                    onClick = { viewModel.selectMode(mode) },
                    label = { Text(interviewModeTitle(mode).removeSuffix(" Interview")) }
                )
            }
        }

        Text("Coaching pack", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (uiState.availablePacks.isEmpty()) {
            Text("No packs available for this mode yet.", color = MaterialTheme.colorScheme.error)
        } else {
            PackDropdown(uiState.availablePacks, uiState.selectedPackId, onSelected = viewModel::selectPack)
        }

        OutlinedTextField(
            value = uiState.topic,
            onValueChange = viewModel::updateTopic,
            label = { Text("Topic") },
            placeholder = { Text(topicPlaceholder(uiState.mode)) },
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

        Text("Difficulty", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InterviewDifficulty.entries.forEach { difficulty ->
                FilterChip(
                    selected = uiState.difficulty == difficulty,
                    onClick = { viewModel.selectDifficulty(difficulty) },
                    label = { Text(difficulty.name.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        if (uiState.mode == InterviewMode.BEHAVIOURAL) {
            Text("Framework", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                Text("Challenge mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Counter-questions on assumptions and gaps", style = MaterialTheme.typography.bodySmall)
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
                    Text("Use my library", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Ground questions in your imported documents when relevant", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = uiState.useLibrary, onCheckedChange = viewModel::toggleUseLibrary)
            }
        }

        Text("Number of questions: ${uiState.targetQuestionCount}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 5, 8).forEach { count ->
                FilterChip(
                    selected = uiState.targetQuestionCount == count,
                    onClick = { viewModel.selectTargetQuestionCount(count) },
                    label = { Text("$count") }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { viewModel.startInterview() },
            enabled = uiState.topic.isNotBlank() && uiState.selectedPackId.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Start Interview")
        }
    }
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
                Text(selectedName.ifBlank { "Select a pack" })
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
private fun QuestionSection(uiState: InterviewUiState, viewModel: InterviewViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { uiState.currentQuestionNumber.toFloat() / uiState.targetQuestionCount.toFloat() },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Question ${uiState.currentQuestionNumber} of ${uiState.targetQuestionCount}",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        )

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
                            contentDescription = if (uiState.isSpeaking) "Reading question aloud" else "Read question aloud"
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = uiState.answerInput,
            onValueChange = viewModel::updateAnswerInput,
            label = { Text("Your answer") },
            enabled = uiState.screenPhase == InterviewScreenPhase.ASKING,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
        )

        Spacer(Modifier.height(16.dp))

        if (uiState.screenPhase == InterviewScreenPhase.EVALUATING) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.height(20.dp).width(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(uiState.statusMessage.ifBlank { "Working..." })
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { viewModel.submitAnswer() },
                    enabled = uiState.answerInput.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Submit Answer")
                }
                OutlinedButton(onClick = { viewModel.endInterviewEarly() }) {
                    Text("End Early")
                }
            }
        }
    }
}

@Composable
private fun CompletedSection(sessionId: String?, onViewReport: () -> Unit, onDone: () -> Unit) {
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
        Text("Interview complete", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onViewReport, enabled = sessionId != null, modifier = Modifier.fillMaxWidth()) {
            Text("View Report")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onDone) { Text("Back to Home") }
    }
}
