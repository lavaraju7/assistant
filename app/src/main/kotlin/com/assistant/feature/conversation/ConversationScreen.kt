package com.assistant.feature.conversation

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.assistant.ui.components.DictationMic
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.assistant.BuildConfig
import com.assistant.R
import com.assistant.domain.session.Turn
import com.assistant.domain.session.TurnRole
import com.assistant.ui.components.readableContentWidth

@Composable
fun ConversationScreen(
    viewModel: ConversationViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToEvaluation: (turnId: String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ConversationContent(
        uiState = uiState,
        onSendMessage = viewModel::sendMessage,
        onStop = viewModel::stopGeneration,
        onRetry = viewModel::retryLastTurn,
        onNewChat = viewModel::startNewChat,
        onShowDebugPrompt = viewModel::showDebugPrompt,
        onHideDebugPrompt = viewModel::hideDebugPrompt,
        onNavigateBack = onNavigateBack,
        onNavigateToModels = onNavigateToModels,
        onNavigateToEvaluation = onNavigateToEvaluation,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationContent(
    uiState: ConversationUiState,
    onSendMessage: (String) -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onNewChat: () -> Unit,
    onShowDebugPrompt: () -> Unit,
    onHideDebugPrompt: () -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToEvaluation: (turnId: String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Auto-scroll to bottom on new turns or incoming streaming tokens
    LaunchedEffect(uiState.turns.size, uiState.currentStreamingText) {
        val totalCount = uiState.turns.size + (if (uiState.isGenerating && uiState.currentStreamingText.isNotEmpty()) 1 else 0)
        if (totalCount > 0) {
            listState.animateScrollToItem(totalCount - 1)
        }
    }

    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = stringResource(R.string.chat_title),
                subtitle = uiState.activeModelName,
                brush = com.assistant.ui.theme.AssistantGradients.accent,
                onBack = onNavigateBack,
                actions = {
                    // New Chat Button
                    IconButton(
                        onClick = {
                            inputText = ""
                            onNewChat()
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.chat_btn_new), tint = androidx.compose.ui.graphics.Color.White)
                    }

                    // Debug-build-only Prompt Viewer (M3 Task 6)
                    if (BuildConfig.DEBUG) {
                        IconButton(onClick = onShowDebugPrompt) {
                            Icon(Icons.Default.BugReport, contentDescription = stringResource(R.string.chat_debug_prompt), tint = androidx.compose.ui.graphics.Color.White)
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (uiState.isReadOnly) {
                Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.conversation_read_only),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.navigationBarsPadding().readableContentWidth().padding(16.dp)
                    )
                }
            } else ConversationInputBar(
                text = inputText,
                onTextChanged = { inputText = it },
                onSend = {
                    onSendMessage(inputText)
                    inputText = ""
                },
                onStop = onStop,
                isGenerating = uiState.isGenerating,
                hasModel = uiState.hasChatModel
            )
        },
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
        ) {
            // Error State: No Model Installed (M3 Task 5)
            if (!uiState.hasChatModel) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.chat_no_model_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.chat_no_model_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onNavigateToModels,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(stringResource(R.string.chat_btn_manage_models))
                        }
                    }
                }
            }

            // Error Banner during generation (M3 Task 5)
            uiState.error?.let { errorMsg ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.chat_error),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(stringResource(R.string.chat_btn_retry))
                        }
                    }
                }
            }

            // Messages List
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(uiState.turns, key = { it.id }) { turn ->
                    TurnBubble(
                        turn = turn,
                        isLastTurn = turn == uiState.turns.lastOrNull(),
                        isGenerating = uiState.isGenerating,
                        onRetry = onRetry,
                        onEvaluate = { onNavigateToEvaluation(turn.id) },
                        citedChunks = uiState.citedChunksByTurnId[turn.id] ?: emptyMap()
                    )
                }

                // Streaming assistant bubble (M3 Task 3)
                if (uiState.isGenerating && uiState.currentStreamingText.isNotEmpty()) {
                    item(key = "streaming_turn") {
                        StreamingAssistantBubble(text = uiState.currentStreamingText)
                    }
                } else if (uiState.isGenerating) {
                    item(key = "generating_indicator") {
                        GeneratingIndicator()
                    }
                }

                // Stopped indicator (M3 Task 5)
                if (uiState.isStopped && !uiState.isGenerating) {
                    item(key = "stopped_indicator") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.chat_stopped),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }
    }

    // Debug Prompt Viewer Modal (M3 Task 6)
    if (uiState.isDebugPromptVisible && BuildConfig.DEBUG) {
        AlertDialog(
            onDismissRequest = onHideDebugPrompt,
            title = {
                Text(
                    text = stringResource(R.string.chat_exact_assembled_prompt),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .verticalScroll(rememberScrollState())
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(12.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = uiState.debugPrompt ?: stringResource(R.string.chat_no_prompt_captured_yet),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onHideDebugPrompt) {
                    Text(stringResource(R.string.profile_close))
                }
            }
        )
    }
}

@Composable
fun TurnBubble(
    turn: Turn,
    isLastTurn: Boolean,
    isGenerating: Boolean,
    onRetry: () -> Unit,
    onEvaluate: () -> Unit = {},
    citedChunks: Map<Int, com.assistant.domain.knowledge.DocumentChunk> = emptyMap()
) {
    val isUser = turn.role == TurnRole.USER
    var showCitedPassages by remember { mutableStateOf(false) }

    if (showCitedPassages) {
        CitedPassagesDialog(chunks = citedChunks.values.toList(), onDismiss = { showCitedPassages = false })
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        // Message bubble
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                // Model replies are formatted (bold, bullets, maths symbols); the user's text is shown as typed.
                text = if (isUser) androidx.compose.ui.text.AnnotatedString(turn.text) else com.assistant.ui.text.ChatMarkdown.format(turn.text),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        // User turn communication evaluation action (M5 Task 3)
        if (isUser) {
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.widthIn(max = 300.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onEvaluate,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.conversation_action_evaluate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Assistant attribution and retry controls (M3 Tasks 3 & 4)
        if (!isUser) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                // Source attribution chip: "Model knowledge" or "From your library" (M3 Task 4, M7 Task 5/6)
                SuggestionChip(
                    onClick = { if (citedChunks.isNotEmpty()) showCitedPassages = true },
                    label = {
                        Text(
                            text = turn.sourceLabel?.ifBlank { null } ?: stringResource(R.string.chat_source_model_knowledge),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.height(24.dp)
                )

                // Retry button for last assistant turn
                if (isLastTurn && !isGenerating) {
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onRetry,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.chat_btn_retry),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CitedPassagesDialog(chunks: List<com.assistant.domain.knowledge.DocumentChunk>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_cited_passages)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                chunks.forEach { chunk ->
                    val pageLabel = chunk.page?.let { stringResource(R.string.chat_passage_page, it) }
                    val label = listOfNotNull(chunk.documentTitle, chunk.sectionTitle, pageLabel).joinToString(" · ")
                    if (label.isNotBlank()) {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                    }
                    Text(chunk.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.profile_close)) }
        }
    )
}

@Composable
fun StreamingAssistantBubble(text: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.chat_generating),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
fun GeneratingIndicator() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.chat_generating),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
fun ConversationInputBar(
    text: String,
    onTextChanged: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    isGenerating: Boolean,
    hasModel: Boolean
) {
    Surface(
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        // The surface runs behind the gesture bar; the controls sit above it.
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .readableContentWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChanged,
                placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
                trailingIcon = {
                    DictationMic(owner = "chat_message", text = text, onTextChange = onTextChanged, enabled = hasModel && !isGenerating)
                },
                enabled = hasModel && !isGenerating,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f),
                maxLines = 4
            )

            Spacer(modifier = Modifier.width(8.dp))

            if (isGenerating) {
                // Stop Button (M3 Task 3)
                FilledIconButton(
                    onClick = onStop,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.chat_btn_stop),
                        tint = MaterialTheme.colorScheme.onError
                    )
                }
            } else {
                // Send Button
                FilledIconButton(
                    onClick = onSend,
                    enabled = text.isNotBlank() && hasModel,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.chat_send)
                    )
                }
            }
        }
    }
}
