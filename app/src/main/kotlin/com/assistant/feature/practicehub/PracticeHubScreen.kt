package com.assistant.feature.practicehub

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.interview.InterviewMode
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.IconBadge
import com.assistant.ui.components.PillChip
import com.assistant.ui.components.readableContentWidth

private val CoralAccent = Color(0xFFF08A6B)
private val PinkAccent = Color(0xFFE0569B)

/**
 * Practice tab (M10 Task 9, decision 28): every practice mode, grouped by track, then the
 * secondary resources. A mode that needs a missing model is shown disabled with the reason.
 */
@Composable
fun PracticeHubScreen(
    viewModel: PracticeHubViewModel,
    onOpenChat: () -> Unit,
    onOpenSpeakingPractice: () -> Unit,
    onOpenInterview: (InterviewMode) -> Unit,
    onOpenDrills: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val chatBadge = if (state.hasChatModel || state.isLoading) null else stringResource(R.string.action_chat_disabled)
    val chatOk = state.hasChatModel || state.isLoading

    Column(Modifier.fillMaxSize()) {
        GradientTopBar(title = stringResource(R.string.hub_title))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .readableContentWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle(stringResource(R.string.hub_communication))
            ModeCard(stringResource(R.string.action_speaking), stringResource(R.string.action_speaking_desc), Icons.Default.Mic, CoralAccent, true, null, onOpenSpeakingPractice)
            ModeCard(stringResource(R.string.action_chat), stringResource(R.string.action_chat_desc), Icons.Default.Chat, CoralAccent, chatOk, chatBadge, onOpenChat)

            SectionTitle(stringResource(R.string.hub_interview))
            ModeCard(stringResource(R.string.mode_technical), stringResource(R.string.mode_technical_desc), Icons.Default.Psychology, PinkAccent, chatOk, chatBadge) {
                onOpenInterview(InterviewMode.TECHNICAL)
            }
            ModeCard(stringResource(R.string.mode_behavioural), stringResource(R.string.mode_behavioural_desc), Icons.Default.Groups, PinkAccent, chatOk, chatBadge) {
                onOpenInterview(InterviewMode.BEHAVIOURAL)
            }
            ModeCard(stringResource(R.string.mode_scenario), stringResource(R.string.mode_scenario_desc), Icons.Default.Route, PinkAccent, chatOk, chatBadge) {
                onOpenInterview(InterviewMode.SCENARIO)
            }

            // Practice only (owner, 2026-12-06): Library and Progress have their own tabs; Profile,
            // Models and Coaching packs are in Settings and the Home header.
            SectionTitle(stringResource(R.string.hub_your_practice))
            ResourceRow(stringResource(R.string.resource_drills), stringResource(R.string.resource_drills_desc), Icons.Default.FitnessCenter, onOpenDrills)
            ResourceRow(stringResource(R.string.action_history), stringResource(R.string.resource_history_desc), Icons.Default.History, onOpenHistory)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun ModeCard(
    title: String,
    description: String,
    icon: ImageVector,
    tint: Color,
    enabled: Boolean,
    disabledBadge: String?,
    onClick: () -> Unit
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = icon, tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant, shape = MaterialTheme.shapes.medium)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                disabledBadge?.let {
                    Spacer(Modifier.height(4.dp))
                    PillChip(text = it)
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Secondary destinations are compact rows so they do not compete with the practice modes. */
@Composable
private fun ResourceRow(title: String, description: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = CoralAccent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
