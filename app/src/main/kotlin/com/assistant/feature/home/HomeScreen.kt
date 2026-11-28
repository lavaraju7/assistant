package com.assistant.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.components.GradientHeroHeader
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.components.IconBadge
import com.assistant.ui.components.PillChip
import com.assistant.ui.theme.AssistantGradients

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToModels: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToChat: () -> Unit = {},
    onNavigateToPractice: (String?) -> Unit = {},
    onNavigateToInterview: (com.assistant.domain.interview.InterviewMode) -> Unit = {},
    onNavigateToKnowledgeLibrary: () -> Unit = {},
    onNavigateToCoachingPacks: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToRecommendations: () -> Unit = {},
    onNavigateToProgress: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                // The hero header pads itself below the status bar so its gradient can fill it.
                .padding(bottom = innerPadding.calculateBottomPadding())
                .verticalScroll(rememberScrollState()),
        ) {
            HomeHeroHeader(
                userName = uiState.userName,
                hasChatModel = uiState.hasChatModel,
                chatModelName = uiState.chatModelName,
                onNavigateToProfile = onNavigateToProfile,
                onNavigateToSettings = onNavigateToSettings,
                onNavigateToModels = onNavigateToModels,
            )

            Column(
                modifier = Modifier
                    .readableContentWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Today's Recommended Practice (M8 Task 5)
                uiState.todayPracticeRecommendation?.let { rec ->
                    TodayPracticeCard(
                        recommendation = rec,
                        onStart = { onNavigateToPractice(rec.exerciseId) },
                        onViewAll = onNavigateToRecommendations
                    )
                }

                Text(
                    text = stringResource(R.string.quick_start_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                // Activity 1: AI Chat
                ActivityCard(
                    title = stringResource(R.string.action_chat),
                    description = stringResource(R.string.action_chat_desc),
                    icon = Icons.Default.Chat,
                    badgeColor = CoralAccent,
                    isEnabled = uiState.hasChatModel,
                    disabledBadge = if (!uiState.hasChatModel) stringResource(R.string.action_chat_disabled) else null,
                    onClick = onNavigateToChat
                )

                // Activity 2: Speaking Practice (M4)
                ActivityCard(
                    title = stringResource(R.string.action_speaking),
                    description = stringResource(R.string.action_speaking_desc),
                    icon = Icons.Default.Mic,
                    badgeColor = CoralAccent,
                    isEnabled = true,
                    disabledBadge = null,
                    onClick = { onNavigateToPractice(null) }
                )

                // Activity 3a-3c: Mock Interviews (M6) - one screen, three modes, three entry points (ARCHITECTURE.md amendment A8)
                ActivityCard(
                    title = "Technical Interview",
                    description = "Programming, data structures, systems, databases",
                    icon = Icons.Default.Psychology,
                    badgeColor = PinkAccent,
                    isEnabled = uiState.hasChatModel,
                    disabledBadge = if (!uiState.hasChatModel) stringResource(R.string.action_chat_disabled) else null,
                    onClick = { onNavigateToInterview(com.assistant.domain.interview.InterviewMode.TECHNICAL) }
                )
                ActivityCard(
                    title = "Behavioural Interview",
                    description = "Leadership, ownership, conflict, STAR/CAR/SOAR",
                    icon = Icons.Default.Psychology,
                    badgeColor = PinkAccent,
                    isEnabled = uiState.hasChatModel,
                    disabledBadge = if (!uiState.hasChatModel) stringResource(R.string.action_chat_disabled) else null,
                    onClick = { onNavigateToInterview(com.assistant.domain.interview.InterviewMode.BEHAVIOURAL) }
                )
                ActivityCard(
                    title = "Scenario Interview",
                    description = "Realistic situations and reasoning under constraints",
                    icon = Icons.Default.Psychology,
                    badgeColor = PinkAccent,
                    isEnabled = uiState.hasChatModel,
                    disabledBadge = if (!uiState.hasChatModel) stringResource(R.string.action_chat_disabled) else null,
                    onClick = { onNavigateToInterview(com.assistant.domain.interview.InterviewMode.SCENARIO) }
                )

                // Activity 3d: Knowledge library (M7)
                ActivityCard(
                    title = "Knowledge Library",
                    description = "Import documents to ground answers in (${uiState.knowledgeDocumentsCount} indexed)",
                    icon = Icons.Default.LibraryBooks,
                    badgeColor = CoralAccent,
                    isEnabled = true,
                    onClick = onNavigateToKnowledgeLibrary
                )

                // Activity 3e: Coaching Packs (M7 Task 8)
                ActivityCard(
                    title = stringResource(R.string.action_packs),
                    description = "${uiState.coachingPacksCount} packs installed • active: ${uiState.activePackName ?: "None"}",
                    icon = Icons.Default.AutoAwesome,
                    badgeColor = CoralAccent,
                    isEnabled = true,
                    onClick = onNavigateToCoachingPacks
                )

                // Activity 3f: Personal Profile & Memory (M8 Task 4)
                ActivityCard(
                    title = "Profile & Memory",
                    description = "Personal goals, learned skills, and coaching memory",
                    icon = Icons.Default.Person,
                    badgeColor = CoralAccent,
                    isEnabled = true,
                    onClick = onNavigateToProfile
                )

                // Activity 3g: Exercise Recommendations (M8 Task 5)
                ActivityCard(
                    title = "Recommended Drills",
                    description = "Personalized queue based on review cards & weaknesses",
                    icon = Icons.Default.FitnessCenter,
                    badgeColor = CoralAccent,
                    isEnabled = true,
                    onClick = onNavigateToRecommendations
                )

                // Activity 3h: Progress Dashboard (M8 Task 6)
                ActivityCard(
                    title = "Progress Dashboard",
                    description = "Speech metrics, AI rubric progression & practice trends",
                    icon = Icons.Default.TrendingUp,
                    badgeColor = CoralAccent,
                    isEnabled = true,
                    onClick = onNavigateToProgress
                )

                // Activity 4: Model Management
                ActivityCard(
                    title = stringResource(R.string.action_models),
                    description = "${uiState.installedModelsCount} models installed • weights & storage",
                    icon = Icons.Default.Storage,
                    badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    isEnabled = true,
                    onClick = onNavigateToModels
                )

                // Activity 5: Session History
                ActivityCard(
                    title = stringResource(R.string.action_history),
                    description = "${uiState.sessionsCount} past sessions recorded",
                    icon = Icons.Default.History,
                    badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    isEnabled = true,
                    onClick = onNavigateToHistory
                )

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

private val CoralAccent = Color(0xFFF08A6B)
private val PinkAccent = Color(0xFFE0569B)

@Composable
private fun HomeHeroHeader(
    userName: String,
    hasChatModel: Boolean,
    chatModelName: String?,
    onNavigateToProfile: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToModels: () -> Unit,
) {
    GradientHeroHeader(brush = AssistantGradients.brand, modifier = Modifier.fillMaxWidth()) {
        // Lines up with the activity cards below, which are capped at a readable width.
        Column(modifier = Modifier.readableContentWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (userName.isNotBlank()) "Hello, $userName" else stringResource(R.string.home_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Row {
                    IconButton(onClick = onNavigateToProfile) {
                        Icon(Icons.Default.Person, contentDescription = "Personal Profile", tint = Color.White)
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillChip(
                    text = stringResource(R.string.offline_badge),
                    containerColor = Color.White.copy(alpha = 0.18f),
                    contentColor = Color.White,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.10f), MaterialTheme.shapes.large)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (hasChatModel) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color.White,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasChatModel) stringResource(R.string.home_status_ready) else stringResource(R.string.home_status_no_model),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    if (hasChatModel && chatModelName != null) {
                        Text(
                            text = "Active model: $chatModelName",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
                if (!hasChatModel) {
                    Button(onClick = onNavigateToModels) {
                        Text(stringResource(R.string.action_models))
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityCard(
    title: String,
    description: String,
    icon: ImageVector,
    isEnabled: Boolean,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    disabledBadge: String? = null,
    onClick: () -> Unit
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isEnabled, onClick = onClick),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isEnabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(
                icon = icon,
                tint = if (isEnabled) badgeColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                shape = MaterialTheme.shapes.medium,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                    disabledBadge?.let {
                        Spacer(modifier = Modifier.width(8.dp))
                        PillChip(text = it)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
fun TodayPracticeCard(
    recommendation: com.assistant.domain.learning.ExerciseRecommendation,
    onStart: () -> Unit,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = PinkAccent.copy(alpha = 0.14f)
        )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.FitnessCenter,
                        contentDescription = null,
                        tint = PinkAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Today's Practice",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = PinkAccent
                    )
                }

                val priorityLabel = when (recommendation.priority) {
                    1 -> "Review Due"
                    2 -> "Focus Weakness"
                    else -> "Daily Practice"
                }
                PillChip(text = priorityLabel, containerColor = PinkAccent.copy(alpha = 0.18f), contentColor = PinkAccent)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = recommendation.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = recommendation.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.TextButton(onClick = onViewAll) {
                    Text("All Drills")
                }
                Button(onClick = onStart) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Start Drill")
                }
            }
        }
    }
}
