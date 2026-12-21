package com.assistant.feature.profile

import com.assistant.ui.components.FlatCard
import com.assistant.ui.components.SourceLabel
import com.assistant.domain.profile.UsualSpeaking
import java.util.Locale
import kotlin.math.roundToInt
import com.assistant.ui.asString
import com.assistant.R
import com.assistant.ui.theme.inkOn
import com.assistant.ui.theme.statusColors
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.assistant.ui.components.DictationMic
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.Confidence
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillInsight
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.components.VButton
import com.assistant.ui.components.VOutlinedButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onNavigateBack: () -> Unit,
    onUpdateGoals: (String) -> Unit,
    onUpdateItemStatus: (String, MemoryItemStatus) -> Unit,
    onDismissSkill: (String) -> Unit = {},
    onRestoreSkill: (String) -> Unit = {},
    onDeleteSkill: (String) -> Unit = {},
    onAddMemoryItem: (MemoryItemType, String) -> Unit,
    onEditMemoryItem: (String, String) -> Unit,
    onDeleteMemoryItem: (String) -> Unit,
    onSelectForEvidence: (MemoryItemWithEvidence?) -> Unit,
    onSetEditingItem: (MemoryItem?) -> Unit,
    onSetShowAddDialog: (Boolean) -> Unit,
    onSetShowClearAllDialog: (Boolean) -> Unit,
    onClearAllMemory: () -> Unit,
    onClearErrorMessage: () -> Unit,
    onOpenLearningPriorities: () -> Unit = {},
    onOpenCommunicationProfile: () -> Unit = {},
    onOpenLens: () -> Unit = {},
    onStartActivity: (PracticeActivity) -> Unit = {}
) {
    Scaffold(
        topBar = {
            com.assistant.ui.components.ScreenTopBar(
                title = stringResource(R.string.profile_profile_learning_memory),
                onBack = onNavigateBack,
                actions = {
                    IconButton(onClick = { onSetShowClearAllDialog(true) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.profile_wipe_memory))
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.isLoading) {
            com.assistant.ui.components.LoadingState(Modifier.padding(padding).readableContentWidth())
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .readableContentWidth()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Error banner if any
            if (uiState.errorMessage != null) {
                item {
                    FlatCard(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = uiState.errorMessage.asString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearErrorMessage) {
                                Text(stringResource(R.string.btn_dismiss))
                            }
                        }
                    }
                }
            }

            item { PartTitle(stringResource(R.string.profile_part_told)) }

            // User Profile Goals Card
            item {
                GoalsCard(
                    userName = uiState.userName,
                    userGoals = uiState.userGoals,
                    onSaveGoals = onUpdateGoals
                )
            }

            // Learning priorities (M10 Task 8, SPEC.md H1)
            item {
                FlatCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenLearningPriorities)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(com.assistant.R.string.priorities_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(com.assistant.R.string.priorities_profile_card_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                FlatCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenCommunicationProfile)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.about_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.about_profile_card_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { PartTitle(stringResource(R.string.profile_part_measured)) }
            item { MeasuredSpeakingCard(uiState.usualSpeaking) }

            item { PartTitle(stringResource(R.string.profile_part_learned)) }

            // Native-language lens (P3.3): only when the first language has a profile.
            uiState.lensLanguage?.let { language ->
                item {
                    FlatCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenLens)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.resource_lens, language),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.resource_lens_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Skills Section
            item {
                Text(
                    text = stringResource(R.string.profile_tracked_skills, uiState.skills.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (uiState.skills.isEmpty()) {
                item {
                    FlatCard(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.profile_no_skills_evaluated_yet_complete),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                item {
                    Text(
                        text = stringResource(R.string.profile_noticed_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(uiState.skills, key = { it.id }) { skill ->
                    SkillCard(
                        skill = skill,
                        evidence = uiState.evidenceBySkill[skill.id].orEmpty(),
                        insight = uiState.insightBySkill[skill.id],
                        onStartActivity = onStartActivity,
                        onDismiss = { onDismissSkill(skill.id) },
                        onRestore = { onRestoreSkill(skill.id) },
                        onDelete = { onDeleteSkill(skill.id) }
                    )
                }
            }

            // Personal Memory Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.profile_personal_memory, uiState.memoryItems.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    VOutlinedButton(onClick = { onSetShowAddDialog(true) }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.profile_add_memory))
                    }
                }
            }

            if (uiState.memoryItems.isEmpty()) {
                item {
                    FlatCard(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.profile_no_personal_memory_recorded_recurring),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.memoryItems, key = { it.item.id }) { itemWithEvidence ->
                    MemoryItemCard(
                        itemWithEvidence = itemWithEvidence,
                        onViewEvidence = { onSelectForEvidence(itemWithEvidence) },
                        onEdit = { onSetEditingItem(itemWithEvidence.item) },
                        onReject = { onUpdateItemStatus(itemWithEvidence.item.id, MemoryItemStatus.REJECTED) },
                        onConfirm = { onUpdateItemStatus(itemWithEvidence.item.id, MemoryItemStatus.CONFIRMED) },
                        onDelete = { onDeleteMemoryItem(itemWithEvidence.item.id) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    // Evidence Dialog
    if (uiState.selectedItemForEvidence != null) {
        EvidenceDialog(
            itemWithEvidence = uiState.selectedItemForEvidence,
            onDismiss = { onSelectForEvidence(null) }
        )
    }

    // Add Memory Item Dialog
    if (uiState.showAddDialog) {
        AddMemoryItemDialog(
            onDismiss = { onSetShowAddDialog(false) },
            onConfirm = onAddMemoryItem
        )
    }

    // Edit Memory Item Dialog
    if (uiState.editingItem != null) {
        EditMemoryItemDialog(
            item = uiState.editingItem,
            onDismiss = { onSetEditingItem(null) },
            onConfirm = { newText -> onEditMemoryItem(uiState.editingItem.id, newText) }
        )
    }

    // Clear All Confirmation Dialog
    if (uiState.showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { onSetShowClearAllDialog(false) },
            title = { Text(stringResource(R.string.profile_wipe_all_learning_memory)) },
            text = {
                Text(stringResource(R.string.profile_this_will_permanently_delete_all))
            },
            confirmButton = {
                VButton(
                    onClick = onClearAllMemory,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.profile_wipe_everything))
                }
            },
            dismissButton = {
                TextButton(onClick = { onSetShowClearAllDialog(false) }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}

@Composable
private fun GoalsCard(
    userName: String,
    userGoals: String,
    onSaveGoals: (String) -> Unit
) {
    var isEditing by remember { mutableStateOf(false) }
    var currentGoals by remember(userGoals) { mutableStateOf(userGoals) }

    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = if (userName.isNotBlank()) stringResource(R.string.profile_profile, userName) else stringResource(R.string.profile_personal_goals),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (isEditing) {
                OutlinedTextField(
                    value = currentGoals,
                    onValueChange = { currentGoals = it },
                    label = { Text(stringResource(R.string.profile_primary_goals)) },
                    trailingIcon = { DictationMic("profile_goals", currentGoals, { currentGoals = it }) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        currentGoals = userGoals
                        isEditing = false
                    }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                    VButton(onClick = {
                        onSaveGoals(currentGoals)
                        isEditing = false
                    }) {
                        Text(stringResource(R.string.profile_save))
                    }
                }
            } else {
                Text(
                    text = if (userGoals.isNotBlank()) userGoals else stringResource(R.string.profile_no_primary_goals_set_tap),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (userGoals.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                VOutlinedButton(onClick = { isEditing = true }) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.profile_edit_goals))
                }
            }
        }
    }
}

@Composable
private fun SkillCard(
    skill: Skill,
    evidence: List<SkillObservation>,
    insight: SkillInsight?,
    onStartActivity: (PracticeActivity) -> Unit,
    onDismiss: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit = {}
) {
    FlatCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                StatusChip(
                    text = skill.category.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                    color = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (skill.isProvisional || skill.level == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(text = stringResource(R.string.home_progress_no_data), color = statusColors().cautionContainer)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.profile_based_on_session_s, skill.sessionCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.profile_requires_at_least_3_observations),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.profile_level_5_0, skill.level.toString()),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.profile_based_on_sessions_observations_spread, skill.sessionCount, skill.observationCount, skill.spread),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    when (skill.trend) {
                        SkillTrend.IMPROVING -> StatusChip(text = stringResource(R.string.progress_improving), color = statusColors().goodContainer)
                        SkillTrend.REGRESSING -> StatusChip(text = stringResource(R.string.profile_regressing), color = statusColors().badContainer)
                        SkillTrend.STABLE -> StatusChip(text = stringResource(R.string.profile_stable), color = MaterialTheme.colorScheme.surfaceVariant)
                        SkillTrend.INSUFFICIENT_DATA -> {}
                    }
                }
            }

            // What stands behind the rating, how far to trust it, and what to practise (decision 133).
            if (insight != null && insight.evidence.confidence != null) {
                Spacer(modifier = Modifier.height(8.dp))
                InsightBlock(insight, onStartActivity)
            }

            if (evidence.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.profile_noticed_evidence),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                evidence.forEach { observation ->
                    Text(
                        text = stringResource(R.string.profile_noticed_quote, observation.evidence),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (skill.isDismissed) R.string.profile_noticed_dismissed else R.string.profile_noticed_opinion
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                var confirmDelete by remember { mutableStateOf(false) }
                if (confirmDelete) {
                    AlertDialog(
                        onDismissRequest = { confirmDelete = false },
                        title = { Text(stringResource(R.string.profile_delete_skill_title)) },
                        text = { Text(stringResource(R.string.profile_delete_skill_body)) },
                        confirmButton = {
                            TextButton(onClick = { confirmDelete = false; onDelete() }) {
                                Text(stringResource(R.string.profile_delete_skill))
                            }
                        },
                        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.btn_cancel)) } }
                    )
                }
                TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.profile_delete_skill)) }
                TextButton(onClick = if (skill.isDismissed) onRestore else onDismiss) {
                    Text(stringResource(if (skill.isDismissed) R.string.profile_noticed_restore else R.string.profile_noticed_dismiss))
                }
            }
        }
    }
}

/** Evidence, confidence and a suggested practice for one noticed skill: all counted from stored answers. */
@Composable
private fun InsightBlock(insight: SkillInsight, onStartActivity: (PracticeActivity) -> Unit) {
    val evidence = insight.evidence
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InsightRow(
            stringResource(R.string.profile_insight_evidence_label),
            stringResource(R.string.profile_insight_evidence, evidence.weakCount, evidence.observationCount, evidence.sessionCount)
        )
        InsightRow(
            stringResource(R.string.profile_insight_confidence_label),
            stringResource(
                when (evidence.confidence) {
                    Confidence.HIGH -> R.string.profile_confidence_high
                    Confidence.MODERATE -> R.string.profile_confidence_moderate
                    else -> R.string.profile_confidence_low
                }
            )
        )
        Text(
            text = stringResource(R.string.profile_insight_confidence_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        insight.suggestedActivity?.let { activity ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    InsightRow(stringResource(R.string.profile_insight_action_label), activity.title)
                }
                TextButton(onClick = { onStartActivity(activity) }) { Text(stringResource(R.string.profile_insight_start)) }
            }
        }
    }
}

@Composable
private fun InsightRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MemoryItemCard(
    itemWithEvidence: MemoryItemWithEvidence,
    onViewEvidence: () -> Unit,
    onEdit: () -> Unit,
    onReject: () -> Unit,
    onConfirm: () -> Unit,
    onDelete: () -> Unit
) {
    val item = itemWithEvidence.item

    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val typeColor = when (item.type) {
                        MemoryItemType.GOAL -> MaterialTheme.colorScheme.primaryContainer
                        MemoryItemType.PREFERENCE -> MaterialTheme.colorScheme.secondaryContainer
                        MemoryItemType.RECURRING_MISTAKE -> MaterialTheme.colorScheme.errorContainer
                        MemoryItemType.STRENGTH -> statusColors().goodContainer
                    }
                    StatusChip(text = item.type.name.replace('_', ' '), color = typeColor)

                    val statusColor = when (item.status) {
                        MemoryItemStatus.CONFIRMED -> statusColors().goodContainer
                        MemoryItemStatus.SUGGESTED -> statusColors().cautionContainer
                        MemoryItemStatus.REJECTED -> statusColors().badContainer
                    }
                    StatusChip(text = item.status.name, color = statusColor)
                }

                if (itemWithEvidence.evidenceList.isNotEmpty()) {
                    TextButton(onClick = onViewEvidence) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.profile_evidence, itemWithEvidence.evidenceList.size))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(text = item.content, style = MaterialTheme.typography.bodyLarge)

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.status != MemoryItemStatus.REJECTED) {
                    TextButton(onClick = onReject) {
                        Text(stringResource(R.string.profile_reject), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(onClick = onConfirm) {
                        Text(stringResource(R.string.profile_confirm))
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.profile_edit))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.btn_delete))
                }
            }
        }
    }
}

@Composable
private fun EvidenceDialog(
    itemWithEvidence: MemoryItemWithEvidence,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_evidence_for_memory_item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = itemWithEvidence.item.content,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(itemWithEvidence.evidenceList, key = { it.id }) { ev ->
                        FlatCard(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "\"${ev.excerpt}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.profile_session, ev.sessionId),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
private fun AddMemoryItemDialog(
    onDismiss: () -> Unit,
    onConfirm: (MemoryItemType, String) -> Unit
) {
    var selectedType by remember { mutableStateOf(MemoryItemType.GOAL) }
    var content by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_add_personal_memory)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.profile_select_type), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(MemoryItemType.GOAL, MemoryItemType.PREFERENCE, MemoryItemType.STRENGTH).forEach { type ->
                        VOutlinedButton(
                            onClick = { selectedType = type },
                            colors = if (selectedType == type) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors()
                        ) {
                            Text(type.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(stringResource(R.string.profile_memory_content)) },
                    trailingIcon = { DictationMic("profile_memory_new", content, { content = it }) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            VButton(
                onClick = { onConfirm(selectedType, content) },
                enabled = content.isNotBlank()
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

@Composable
private fun EditMemoryItemDialog(
    item: MemoryItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var content by remember(item) { mutableStateOf(item.content) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_edit_memory_item)) },
        text = {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text(stringResource(R.string.profile_content)) },
                trailingIcon = { DictationMic("profile_memory_edit", content, { content = it }) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            VButton(
                onClick = { onConfirm(content) },
                enabled = content.isNotBlank()
            ) {
                Text(stringResource(R.string.profile_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Surface(
        color = color,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.clip(RoundedCornerShape(12.dp))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = inkOn(color)
        )
    }
}

@Composable
private fun PartTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun MeasuredSpeakingCard(usual: UsualSpeaking?) {
    FlatCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceLabel(measured = true)
            Text(
                text = if (usual == null) stringResource(R.string.settings_targets_usual_none) else stringResource(
                    R.string.settings_targets_usual,
                    usual.medianWpm.roundToInt(),
                    String.format(Locale.getDefault(), "%.1f", usual.medianFillersPer100Words),
                    usual.recordings
                ),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
