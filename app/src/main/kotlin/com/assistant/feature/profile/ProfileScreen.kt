package com.assistant.feature.profile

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillTrend
import com.assistant.ui.components.readableContentWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onNavigateBack: () -> Unit,
    onUpdateGoals: (String) -> Unit,
    onUpdateItemStatus: (String, MemoryItemStatus) -> Unit,
    onAddMemoryItem: (MemoryItemType, String) -> Unit,
    onEditMemoryItem: (String, String) -> Unit,
    onDeleteMemoryItem: (String) -> Unit,
    onSelectForEvidence: (MemoryItemWithEvidence?) -> Unit,
    onSetEditingItem: (MemoryItem?) -> Unit,
    onSetShowAddDialog: (Boolean) -> Unit,
    onSetShowClearAllDialog: (Boolean) -> Unit,
    onClearAllMemory: () -> Unit,
    onClearErrorMessage: () -> Unit,
    onOpenLearningPriorities: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            com.assistant.ui.components.GradientTopBar(
                title = "Profile & Learning Memory",
                onBack = onNavigateBack,
                actions = {
                    IconButton(onClick = { onSetShowClearAllDialog(true) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Wipe Memory", tint = androidx.compose.ui.graphics.Color.White)
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .readableContentWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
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
                    Card(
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
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearErrorMessage) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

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
                Card(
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

            // Skills Section
            item {
                Text(
                    text = "Tracked Skills (${uiState.skills.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (uiState.skills.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No skills evaluated yet. Complete speaking practice or mock interviews to establish skill levels.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.skills, key = { it.id }) { skill ->
                    SkillCard(skill = skill)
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
                        text = "Personal Memory (${uiState.memoryItems.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(onClick = { onSetShowAddDialog(true) }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Memory")
                    }
                }
            }

            if (uiState.memoryItems.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No personal memory recorded. Recurring patterns, goals, and strengths detected across sessions appear here.",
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
            title = { Text("Wipe All Learning Memory?") },
            text = {
                Text("This will permanently delete all tracked skills, observations, personal memory items, spaced repetition cards, and exercise history. This action cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = onClearAllMemory,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Wipe Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { onSetShowClearAllDialog(false) }) {
                    Text("Cancel")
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

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = if (userName.isNotBlank()) "Profile: $userName" else "Personal Goals",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (isEditing) {
                OutlinedTextField(
                    value = currentGoals,
                    onValueChange = { currentGoals = it },
                    label = { Text("Primary Goals") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        currentGoals = userGoals
                        isEditing = false
                    }) {
                        Text("Cancel")
                    }
                    Button(onClick = {
                        onSaveGoals(currentGoals)
                        isEditing = false
                    }) {
                        Text("Save")
                    }
                }
            } else {
                Text(
                    text = if (userGoals.isNotBlank()) userGoals else "No primary goals set. Tap edit to specify your targets.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (userGoals.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { isEditing = true }) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit Goals")
                }
            }
        }
    }
}

@Composable
private fun SkillCard(skill: Skill) {
    Card(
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
                    StatusChip(text = "Not enough data", color = Color(0xFFFFF3CD))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "based on ${skill.sessionCount} session(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Requires at least 3 observations from 2 sessions before establishing a score.",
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
                            text = "Level ${skill.level} / 5.0",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "based on ${skill.sessionCount} sessions (${skill.observationCount} observations • ±${skill.spread} spread)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    when (skill.trend) {
                        SkillTrend.IMPROVING -> StatusChip(text = "Improving", color = Color(0xFFD4EDDA))
                        SkillTrend.REGRESSING -> StatusChip(text = "Regressing", color = Color(0xFFF8D7DA))
                        SkillTrend.STABLE -> StatusChip(text = "Stable", color = MaterialTheme.colorScheme.surfaceVariant)
                        SkillTrend.INSUFFICIENT_DATA -> {}
                    }
                }
            }
        }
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

    Card(modifier = Modifier.fillMaxWidth()) {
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
                        MemoryItemType.STRENGTH -> Color(0xFFD4EDDA)
                    }
                    StatusChip(text = item.type.name.replace('_', ' '), color = typeColor)

                    val statusColor = when (item.status) {
                        MemoryItemStatus.CONFIRMED -> Color(0xFFD4EDDA)
                        MemoryItemStatus.SUGGESTED -> Color(0xFFFFF3CD)
                        MemoryItemStatus.REJECTED -> Color(0xFFF8D7DA)
                    }
                    StatusChip(text = item.status.name, color = statusColor)
                }

                if (itemWithEvidence.evidenceList.isNotEmpty()) {
                    TextButton(onClick = onViewEvidence) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${itemWithEvidence.evidenceList.size} evidence")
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
                        Text("Reject", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(onClick = onConfirm) {
                        Text("Confirm")
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete")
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
        title = { Text("Evidence for Memory Item") },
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
                        Card(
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
                                    text = "Session: ${ev.sessionId}",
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
                Text("Close")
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
        title = { Text("Add Personal Memory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Select Type:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(MemoryItemType.GOAL, MemoryItemType.PREFERENCE, MemoryItemType.STRENGTH).forEach { type ->
                        OutlinedButton(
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
                    label = { Text("Memory Content") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedType, content) },
                enabled = content.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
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
        title = { Text("Edit Memory Item") },
        text = {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Content") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(content) },
                enabled = content.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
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
            fontWeight = FontWeight.Medium
        )
    }
}
