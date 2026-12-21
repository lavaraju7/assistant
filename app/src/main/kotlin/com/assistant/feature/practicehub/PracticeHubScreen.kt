package com.assistant.feature.practicehub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.PracticeActivity
import com.assistant.feature.home.reasonText
import com.assistant.feature.recommendations.DrillRow
import com.assistant.ui.components.EXERCISE_CARD_TAG
import com.assistant.ui.components.KindTag
import com.assistant.ui.components.MissingModelLine
import com.assistant.ui.components.ModelState
import com.assistant.ui.components.ModelStatusChip
import com.assistant.ui.components.PracticeKind
import com.assistant.ui.components.missingModelText
import com.assistant.ui.components.QuietButton
import com.assistant.ui.components.SectionHeader
import com.assistant.ui.components.VCard
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.theme.VaagmiTokens

/**
 * Practice tab (M10 Task 9, decision 28, DESIGN-SPEC.md 6.2): start practising, personalised
 * learning (drills with why each is offered, the baseline, the story bank), then history. A mode
 * whose model is missing says which and offers setup instead of starting and failing.
 */
@Composable
fun PracticeHubScreen(
    viewModel: PracticeHubViewModel,
    onOpenChat: () -> Unit,
    onOpenSpeakingPractice: () -> Unit,
    onOpenDrills: () -> Unit,
    onOpenBaseline: () -> Unit,
    onOpenStories: () -> Unit,
    onOpenLens: () -> Unit,
    onOpenHistory: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit = {},
    onOpenModels: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PracticeHubContent(
        state = state,
        onOpenChat = onOpenChat,
        onOpenSpeakingPractice = onOpenSpeakingPractice,
        onOpenDrills = onOpenDrills,
        onOpenBaseline = onOpenBaseline,
        onOpenStories = onOpenStories,
        onOpenLens = onOpenLens,
        onOpenHistory = onOpenHistory,
        onStartActivity = onStartActivity,
        onOpenModels = onOpenModels
    )
}

@Composable
fun PracticeHubContent(
    state: PracticeHubUiState,
    onOpenChat: () -> Unit,
    onOpenSpeakingPractice: () -> Unit,
    onOpenDrills: () -> Unit,
    onOpenBaseline: () -> Unit,
    onOpenStories: () -> Unit,
    onOpenLens: () -> Unit,
    onOpenHistory: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit,
    onOpenModels: () -> Unit
) {
    // While loading, nothing is shown as missing.
    val speechOk = state.hasSpeechModel || state.isLoading
    val chatOk = state.hasChatModel || state.isLoading
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val expanded = maxWidth >= 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .readableContentWidth()
                .padding(horizontal = VaagmiTokens.Space4, vertical = VaagmiTokens.Space4),
            verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.hub_heading),
                    style = if (expanded) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                com.assistant.ui.components.ProfileButton()
                if (!state.isLoading) {
                    ModelStatusChip(
                        speech = if (state.hasSpeechModel) ModelState.READY else ModelState.MISSING,
                        ai = if (state.hasChatModel) ModelState.READY else ModelState.MISSING,
                        onSetUp = onOpenModels
                    )
                }
            }

            SectionHeader(stringResource(R.string.hub_group_start))
            val speaking: @Composable (Modifier) -> Unit = { m ->
                ModeCard(
                    title = stringResource(R.string.action_speaking),
                    description = stringResource(R.string.action_speaking_desc),
                    icon = Icons.Outlined.Mic,
                    missing = if (speechOk) emptySet() else setOf(ModelRole.ASR),
                    onClick = onOpenSpeakingPractice,
                    onSetUp = onOpenModels,
                    modifier = m
                )
            }
            val chat: @Composable (Modifier) -> Unit = { m ->
                ModeCard(
                    title = stringResource(R.string.action_chat),
                    description = stringResource(R.string.action_chat_desc),
                    icon = Icons.AutoMirrored.Outlined.Chat,
                    missing = if (chatOk) emptySet() else setOf(ModelRole.CHAT),
                    onClick = onOpenChat,
                    onSetUp = onOpenModels,
                    modifier = m
                )
            }
            // The mode that can start comes first; one that needs a model follows, muted.
            val modes = listOf(speechOk to speaking, chatOk to chat).sortedBy { !it.first }.map { it.second }
            if (expanded) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
                    modes.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                }
            } else {
                modes.forEach { it(Modifier.fillMaxWidth()) }
            }

            PersonalisedPanel(
                state = state,
                expanded = expanded,
                onOpenDrills = onOpenDrills,
                onOpenBaseline = onOpenBaseline,
                onOpenStories = onOpenStories,
                onOpenLens = onOpenLens,
                onStartActivity = onStartActivity,
                onOpenModels = onOpenModels
            )

            SectionHeader(stringResource(R.string.hub_group_history))
            LinkCard(
                title = stringResource(R.string.action_history),
                description = stringResource(R.string.hub_history_desc),
                icon = Icons.Outlined.History,
                onClick = onOpenHistory,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Personalised learning on a tinted panel: drills, baseline and story bank (three across when wide). */
@Composable
private fun PersonalisedPanel(
    state: PracticeHubUiState,
    expanded: Boolean,
    onOpenDrills: () -> Unit,
    onOpenBaseline: () -> Unit,
    onOpenStories: () -> Unit,
    onOpenLens: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit,
    onOpenModels: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
            .padding(VaagmiTokens.Space4),
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)
    ) {
        SectionHeader(stringResource(R.string.hub_group_personalised), trailing = stringResource(R.string.hub_personalised_note))
        // Drills first, as one short row of cards with the way to the whole list beside its title.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hub_drills_title), style = MaterialTheme.typography.titleSmall)
                if (state.drillCount > 0) {
                    Text(
                        pluralStringResource(R.plurals.hub_drills_count, state.drillCount, state.drillCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            QuietButton(stringResource(R.string.hub_drills_see_all), onOpenDrills)
        }
        if (state.drills.isNotEmpty()) {
            if (expanded) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
                    state.drills.forEach { row ->
                        DrillCard(row, { onStartActivity(row.recommendation.activity) }, onOpenModels, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            } else {
                state.drills.forEach { row ->
                    DrillCard(row, { onStartActivity(row.recommendation.activity) }, onOpenModels, Modifier.fillMaxWidth())
                }
            }
        }
        // The other two ways to learn from your own speech, side by side at the same weight.
        val baseline: @Composable (Modifier) -> Unit = { m ->
            LinkCard(stringResource(R.string.resource_baseline), stringResource(R.string.resource_baseline_desc), Icons.Outlined.Flag, onOpenBaseline, m)
        }
        val stories: @Composable (Modifier) -> Unit = { m ->
            LinkCard(stringResource(R.string.resource_stories), stringResource(R.string.resource_stories_desc), Icons.Outlined.AutoStories, onOpenStories, m)
        }
        // The lens row only when the user's first language has a profile (P3.3, CC8).
        val links = buildList<@Composable (Modifier) -> Unit> {
            add(baseline)
            add(stories)
            state.lensLanguage?.let { language ->
                add { m ->
                    LinkCard(stringResource(R.string.resource_lens, language), stringResource(R.string.resource_lens_desc), Icons.Outlined.Translate, onOpenLens, m)
                }
            }
        }
        if (expanded) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
                links.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
            }
        } else {
            links.forEach { it(Modifier.fillMaxWidth()) }
        }
    }
}

/**
 * One drill: its tag, title, the reason it is offered and its length. A recommended drill has a coral
 * rule on its left edge and a revision-due one a teal rule; an optional one has none, so the kinds
 * differ by more than the tag's colour. A drill that needs a model says so in one short line and
 * opens setup when tapped, instead of repeating a button on every card.
 */
@Composable
private fun DrillCard(row: DrillRow, onStart: () -> Unit, onSetUp: () -> Unit, modifier: Modifier) {
    val rec = row.recommendation
    val rule = when (row.kind) {
        PracticeKind.Recommended, PracticeKind.Baseline -> MaterialTheme.colorScheme.primary
        is PracticeKind.RevisionDue -> MaterialTheme.colorScheme.secondary
        PracticeKind.Optional -> null
    }
    VCard(
        modifier = modifier
            .testTag(EXERCISE_CARD_TAG)
            .clickable(role = Role.Button, onClick = if (row.canStart) onStart else onSetUp),
        compact = true
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            if (rule != null) {
                Box(Modifier.width(2.dp).fillMaxHeight().background(rule))
                Spacer(Modifier.width(VaagmiTokens.Space3))
            }
            DrillBody(row, rec)
        }
    }
}

@Composable
private fun RowScope.DrillBody(row: DrillRow, rec: ActivityRecommendation) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KindTag(row.kind, Modifier.weight(1f, fill = false))
            Text(
                stringResource(R.string.hub_drill_minutes, rec.estimatedMinutes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = VaagmiTokens.Space2)
            )
        }
        Text(rec.activity.title, style = MaterialTheme.typography.titleSmall)
        Text(
            reasonText(rec.reason),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (!row.canStart) {
            Text(
                stringResource(R.string.hub_drill_needs_setup, missingModelText(row.missingRoles)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** A practice mode: opens it, or says which model it needs and offers setup (never a dead end). */
@Composable
private fun ModeCard(
    title: String,
    description: String,
    icon: ImageVector,
    missing: Set<ModelRole>,
    onClick: () -> Unit,
    onSetUp: () -> Unit,
    modifier: Modifier
) {
    val enabled = missing.isEmpty()
    VCard(
        modifier = modifier
            .testTag(MODE_CARD_TAG)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        CardHeading(icon, title, showArrow = enabled, muted = !enabled)
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!enabled) MissingModelLine(missing, onSetUp)
    }
}

@Composable
private fun LinkCard(title: String, description: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    VCard(modifier = modifier.clickable(role = Role.Button, onClick = onClick), compact = true) {
        CardHeading(icon, title, showArrow = true)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColumnScope.CardHeading(icon: ImageVector, title: String, showArrow: Boolean, muted: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = VaagmiTokens.IconNav), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(VaagmiTokens.IconNav)
        )
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(start = VaagmiTokens.Space3)
        )
        if (showArrow) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Test tag on the two practice-mode cards. */
const val MODE_CARD_TAG = "mode_card"
