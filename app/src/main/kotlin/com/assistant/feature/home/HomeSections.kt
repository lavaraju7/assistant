package com.assistant.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.baseline.BaselineProgress
import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.plan.WeaknessItem
import com.assistant.feature.plan.planItemTitle
import com.assistant.feature.plan.targetText
import com.assistant.feature.plan.valueText
import com.assistant.ui.components.CardTint
import com.assistant.ui.components.ChangeIndicator
import com.assistant.ui.components.EXERCISE_CARD_TAG
import com.assistant.ui.components.ExpandableSection
import com.assistant.ui.components.KindTag
import com.assistant.ui.components.Overline
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.QuietButton
import com.assistant.ui.components.SecondaryButton
import com.assistant.ui.components.SectionHeader
import com.assistant.ui.components.SourceLabel
import com.assistant.ui.components.Step
import com.assistant.ui.components.StepStatus
import com.assistant.ui.components.TaskSteps
import com.assistant.ui.components.VCard
import com.assistant.ui.titleRes
import com.assistant.ui.theme.VaagmiTokens
import kotlin.math.roundToInt

/** Test tag on Home's main card, so a test can check what it holds. */
const val HOME_MAIN_CARD_TAG = "home_main_card"

// ---- State A: the starting point ----

/** The first baseline as the main action: progress through the five tasks and one primary button. */
@Composable
fun BaselineMainCard(baseline: BaselineProgress, onOpen: () -> Unit) {
    val total = BaselineTasks.ALL.size
    VCard(Modifier.fillMaxWidth().testTag(HOME_MAIN_CARD_TAG)) {
        Overline(stringResource(R.string.home_next_step), color = MaterialTheme.colorScheme.primary)
        Text(
            baseline.nextTask?.takeIf { baseline.isInProgress }?.title ?: stringResource(R.string.home_baseline_start),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            stringResource(R.string.home_baseline_progress, baseline.doneCount, total, baseline.minutesLeft),
            style = MaterialTheme.typography.titleMedium
        )
        if (!baseline.isInProgress) {
            Text(
                stringResource(R.string.home_baseline_start_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val next = baseline.nextTask?.id
        TaskSteps(
            BaselineTasks.ALL.map { task ->
                Step(
                    task.title,
                    when {
                        task.id in baseline.current -> StepStatus.DONE
                        task.id == next -> StepStatus.CURRENT
                        else -> StepStatus.TO_DO
                    }
                )
            }
        )
        PrimaryButton(
            text = if (baseline.isInProgress) stringResource(R.string.home_baseline_record_task, baseline.doneCount + 1)
            else stringResource(R.string.home_baseline_start_task),
            onClick = onOpen,
            icon = Icons.Outlined.PlayArrow
        )
        Text(stringResource(R.string.home_baseline_kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- State B: today's practice towards the weekly objective ----

/**
 * The weekly objective and today's exercise in one card (DESIGN-SPEC.md 6.1, state B), joined by a
 * coral rule. "Towards this week's goal" is said only when today's pick really trains the objective.
 */
@Composable
fun TodayCard(state: HomeUiState, actions: HomeActions) {
    val result = state.recommendation ?: return
    val objective = HomeStages.objectiveOf(state.weaknessPlan, result)
    VCard(Modifier.fillMaxWidth().testTag(HOME_MAIN_CARD_TAG)) {
        objective?.let { (item, _) -> ObjectiveStrip(item) }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            Column(Modifier.padding(start = VaagmiTokens.Space4).weight(1f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
                Overline(
                    stringResource(if (objective?.second == true) R.string.home_today_towards else R.string.home_today_title),
                    color = MaterialTheme.colorScheme.primary
                )
                when (result) {
                    is RecommendationResult.Recommended -> RecommendedBody(result, actions)
                    is RecommendationResult.NothingEligible -> NothingEligibleBody(result, actions)
                }
            }
        }
    }
}

/** "THIS WEEK": the objective, where it stands now against its target, and how far is left. */
@Composable
private fun ObjectiveStrip(item: WeaknessItem) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.small)
            .padding(VaagmiTokens.Space3),
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Overline(stringResource(R.string.home_this_week), modifier = Modifier.weight(1f))
            SourceLabel(item.measured)
        }
        Text(planItemTitle(item.key), style = MaterialTheme.typography.titleMedium)
        // Full bar = at target; empty = no progress, or no data yet.
        LinearProgressIndicator(
            progress = { if (item.current == null) 0f else (1.0 - item.gap).toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        Text(
            item.current?.let { stringResource(R.string.home_weak_now, valueText(item.kind, it), targetText(item)) }
                ?: stringResource(R.string.home_weak_nodata, targetText(item)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RecommendedBody(result: RecommendationResult.Recommended, actions: HomeActions) {
    val rec = result.recommendation
    Text(rec.activity.title, style = MaterialTheme.typography.headlineSmall)
    if (rec.activity.description.isNotBlank()) {
        Text(rec.activity.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ReasonLine(rec)
    result.blocked?.let {
        Text(
            stringResource(R.string.home_today_blocked, it.activity.title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    PrimaryButton(
        text = stringResource(R.string.home_start_minutes, rec.estimatedMinutes),
        onClick = { actions.onStartRecommended(rec.activity) },
        icon = Icons.Outlined.PlayArrow,
        modifier = Modifier.fillMaxWidth()
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        SecondaryButton(stringResource(R.string.home_today_something_else), actions.onSomethingElse, Modifier.weight(1f))
        QuietButton(stringResource(R.string.home_today_not_today), actions.onNotToday)
    }
}

/**
 * Why today: teal soft when the reason is measured, coral soft when it is an AI rating, plain
 * otherwise; the evidence label says which (hard rule 5).
 */
@Composable
private fun ReasonLine(rec: ActivityRecommendation) {
    val measured: Boolean? = when (val reason = rec.reason) {
        is RecommendationReason.PlanItem -> reason.measured
        is RecommendationReason.WeakSkill, is RecommendationReason.RecentSlip, is RecommendationReason.WeakInContext -> false
        else -> null
    }
    val scheme = MaterialTheme.colorScheme
    val background = when (measured) {
        true -> scheme.secondaryContainer
        false -> scheme.primaryContainer
        null -> scheme.surfaceContainerLow
    }
    Column(
        Modifier.fillMaxWidth().background(background, MaterialTheme.shapes.small).padding(VaagmiTokens.Space3),
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)
    ) {
        if (measured != null) SourceLabel(measured)
        Text(
            reasonText(rec.reason),
            style = MaterialTheme.typography.bodyMedium,
            color = when (measured) {
                true -> scheme.onSecondaryContainer
                false -> scheme.onPrimaryContainer
                null -> scheme.onSurface
            }
        )
        focusName(rec)?.let {
            Text(stringResource(R.string.home_today_focus, it), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** Nothing can run: the one primary button leads to what fixes it (setup, or the priorities). */
@Composable
private fun NothingEligibleBody(result: RecommendationResult.NothingEligible, actions: HomeActions) {
    val missing = result.missingRoles.isNotEmpty()
    Text(
        stringResource(if (missing) R.string.home_today_none_missing else R.string.home_today_none),
        style = MaterialTheme.typography.bodyMedium
    )
    PrimaryButton(
        text = stringResource(if (missing) R.string.home_set_up_models else R.string.home_change_priorities),
        onClick = if (missing) actions.onNavigateToModels else actions.onOpenPriorities
    )
}

@Composable
fun RestDayCard(onUndo: () -> Unit) {
    VCard(Modifier.fillMaxWidth().testTag(HOME_MAIN_CARD_TAG), tint = CardTint.TEAL) {
        Text(stringResource(R.string.home_rest_day_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.home_rest_day_body), style = MaterialTheme.typography.bodyMedium)
        QuietButton(stringResource(R.string.home_rest_day_undo), onUndo)
    }
}

// ---- State C: done for today ----

/**
 * A quiet completion (DESIGN-SPEC.md 6.1, state C): what was done, its measured pace and change,
 * the one primary button (its feedback, or the plan), then one suggestion from the plan.
 */
@Composable
fun DoneCard(state: HomeUiState, actions: HomeActions) {
    val done = state.completion?.activity ?: state.todayPlan?.lastDone?.activity
    VCard(Modifier.fillMaxWidth().testTag(HOME_MAIN_CARD_TAG)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(VaagmiTokens.IconNav))
            Text(
                done?.let { stringResource(R.string.home_done_title, it.title) } ?: stringResource(R.string.home_done_title_plain),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = VaagmiTokens.Space3)
            )
        }
        state.completion?.paceWpm?.let { pace ->
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.small).padding(VaagmiTokens.Space3),
                verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)
            ) {
                SourceLabel(measured = true)
                Text(
                    stringResource(R.string.home_done_pace, pace.roundToInt()),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                state.completion.paceChange?.let { ChangeIndicator(it) }
            }
        }
        val recordingId = state.completion?.recordingId
        if (recordingId != null) {
            PrimaryButton(stringResource(R.string.home_see_feedback), { actions.onOpenFeedback(recordingId) })
        } else {
            PrimaryButton(stringResource(R.string.home_open_plan_button), actions.onOpenPlan)
        }
        HomeStages.suggestionOf(state.recommendation, state.tomorrowPlan)?.let { next ->
            Overline(stringResource(R.string.home_what_next))
            when (next) {
                is NextSuggestion.RevisionDue -> SecondaryButton(
                    stringResource(R.string.home_next_revision, next.activity.title, next.activity.estimatedMinutes),
                    { actions.onStartActivity(next.activity) }
                )
                is NextSuggestion.Optional -> SecondaryButton(
                    stringResource(R.string.home_next_optional, next.activity.title, next.activity.estimatedMinutes),
                    { actions.onStartActivity(next.activity) }
                )
                // Tomorrow's pick is a note, not something to start now.
                is NextSuggestion.Tomorrow -> Text(
                    stringResource(R.string.home_next_tomorrow, next.activity.title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---- Learning progress (quieter than the main card) ----

/** Up to four rows of the baseline's plan items, each labelled measured or AI opinion. */
@Composable
fun LearningProgressCard(state: HomeUiState, onOpenProgress: () -> Unit) {
    VCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.home_learning_progress), style = MaterialTheme.typography.titleMedium)
        LearningProgressRows(state, onOpenProgress)
    }
}

/** On a phone, learning progress is folded away with a one-line summary. */
@Composable
fun LearningProgressSection(state: HomeUiState, onOpenProgress: () -> Unit) {
    val items = progressItems(state)
    ExpandableSection(
        title = stringResource(R.string.home_learning_progress),
        summary = if (!state.baseline.hasCompletedRound) stringResource(R.string.home_unlocks_after_baseline)
        else pluralStringResource(R.plurals.home_progress_items, items.size, items.size)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) { LearningProgressRows(state, onOpenProgress) }
    }
}

/**
 * Before the first baseline there is nothing to show about change, so this panel shows the baseline
 * itself: how many tasks are recorded, how long is left, and what finishing it unlocks.
 */
@Composable
private fun BeforeBaselineProgress(baseline: BaselineProgress) {
    val total = BaselineTasks.ALL.size
    Text(stringResource(R.string.home_progress_baseline_count, baseline.doneCount, total), style = MaterialTheme.typography.titleSmall)
    LinearProgressIndicator(
        progress = { baseline.doneCount.toFloat() / total },
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
    Text(
        stringResource(R.string.home_progress_baseline_left, baseline.minutesLeft),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(stringResource(R.string.home_progress_unlocks), style = MaterialTheme.typography.bodyMedium)
    Text(
        FocusArea.entries.map { stringResource(it.titleRes) }.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun progressItems(state: HomeUiState): List<WeaknessItem> = state.weaknessPlan?.all.orEmpty().take(MAX_PROGRESS_ROWS)

private const val MAX_PROGRESS_ROWS = 4

@Composable
private fun LearningProgressRows(state: HomeUiState, onOpenProgress: () -> Unit) {
    if (!state.baseline.hasCompletedRound) {
        BeforeBaselineProgress(state.baseline)
        return
    }
    val items = progressItems(state)
    if (items.isEmpty() && state.weaknessPlan != null) {
        Text(stringResource(R.string.home_weak_all_done), style = MaterialTheme.typography.bodyMedium)
    }
    items.forEach { item ->
        Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(planItemTitle(item.key), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                SourceLabel(item.measured)
            }
            Text(
                item.current?.let { stringResource(R.string.home_weak_since_baseline, valueText(item.kind, item.baselineValue), valueText(item.kind, it)) }
                    ?: stringResource(R.string.home_weak_nodata, targetText(item)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (state.showProgress) {
        Text(
            stringResource(R.string.home_stats_line, state.stats.sessionsThisWeek, state.stats.dayStreak),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    QuietButton(stringResource(R.string.home_see_all_progress), onOpenProgress)
}

// ---- Upcoming practice and the quieter links ----

/** At most three cards with a tag each; a sideways row on a phone. Not shown when today is done. */
@Composable
fun UpcomingSection(state: HomeUiState, expanded: Boolean, actions: HomeActions) {
    if (state.stage == HomeStage.DONE || state.restDay) return
    val mainId = if (state.stage == HomeStage.PLAN) {
        (state.recommendation as? RecommendationResult.Recommended)?.recommendation?.activity?.id
    } else null
    val upcoming = HomeStages.upcoming(state.todayPlan, state.tomorrowPlan, mainId)
    if (upcoming.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(
                stringResource(if (state.stage == HomeStage.BASELINE) R.string.home_upcoming_optional else R.string.home_upcoming),
                Modifier.weight(1f)
            )
            QuietButton(stringResource(R.string.home_see_week), actions.onOpenPlan)
        }
        if (expanded) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
                upcoming.forEach { UpcomingCard(it, state.stage, actions, Modifier.weight(1f).fillMaxHeight()) }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
                items(upcoming, key = { it.item.activity.id }) { UpcomingCard(it, state.stage, actions, Modifier.width(280.dp)) }
            }
        }
        if (state.reviewsWaiting > 0) {
            Text(
                pluralStringResource(R.plurals.home_reviews_waiting, state.reviewsWaiting, state.reviewsWaiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UpcomingCard(upcoming: UpcomingItem, stage: HomeStage, actions: HomeActions, modifier: Modifier) {
    val activity = upcoming.item.activity
    VCard(modifier.testTag(EXERCISE_CARD_TAG).clickable(role = Role.Button) { actions.onStartActivity(activity) }, compact = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
            KindTag(HomeStages.kindOf(stage, upcoming.item.reason))
            if (upcoming.tomorrow) {
                Text(stringResource(R.string.home_upcoming_tomorrow), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(activity.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            stringResource(R.string.drills_row_meta, stringResource(activity.area.titleRes), activity.estimatedMinutes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * A chat to continue, then a "Personalised learning" group with the repeat baseline when due and the
 * story bank: quiet links, no buttons.
 */
@Composable
fun SecondaryLinks(state: HomeUiState, actions: HomeActions) {
    val baseline = state.baseline
    state.continueSession?.let { session ->
        LinkRow(
            title = stringResource(R.string.home_continue_chat),
            body = stringResource(
                R.string.home_continue_last,
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                    .format(java.util.Date(session.endedAt ?: session.startedAt))
            ),
            onClick = { actions.onContinueSession(session) }
        )
    }
    SectionHeader(stringResource(R.string.home_personalised_learning), Modifier.padding(top = VaagmiTokens.Space3))
    if (baseline.hasCompletedRound && (baseline.isInProgress || state.baselineRepeatDue)) {
        LinkRow(
            title = stringResource(if (baseline.isInProgress) R.string.home_baseline_continue else R.string.home_baseline_repeat),
            body = if (baseline.isInProgress) stringResource(R.string.home_baseline_continue_desc, baseline.doneCount, BaselineTasks.ALL.size, baseline.minutesLeft)
            else stringResource(R.string.home_baseline_repeat_desc),
            onClick = actions.onOpenBaseline
        )
    }
    LinkRow(stringResource(R.string.home_stories_title), stringResource(R.string.resource_stories_desc), actions.onOpenStories)
}

@Composable
private fun LinkRow(title: String, body: String, onClick: () -> Unit) {
    VCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick), compact = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** No learning priorities saved yet: a secondary action, so the state's primary stays the only one. */
@Composable
fun SetupCard(onOpenPriorities: () -> Unit) {
    VCard(Modifier.fillMaxWidth(), compact = true) {
        Text(stringResource(R.string.home_setup_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.home_setup_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SecondaryButton(stringResource(R.string.home_setup_action), onOpenPriorities)
    }
}

/** A recording the app closed on during analysis (PLAN.md U2d): analyse it, or delete it after asking. */
@Composable
fun InterruptedTakeCard(startedAt: Long, neverAnalysed: Boolean, onAnalyse: () -> Unit, onDiscard: () -> Unit) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val date = remember(startedAt) { com.assistant.ui.components.formatListDateTime(startedAt) }
    VCard(Modifier.fillMaxWidth(), tint = CardTint.CORAL, compact = true) {
        Text(stringResource(R.string.home_interrupted_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(if (neverAnalysed) R.string.home_not_analysed_body else R.string.home_interrupted_body, date),
            style = MaterialTheme.typography.bodyMedium
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            QuietButton(stringResource(R.string.home_interrupted_discard), { confirmDiscard = true })
            SecondaryButton(stringResource(R.string.home_interrupted_analyse), onAnalyse)
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.home_interrupted_discard_title)) },
            text = { Text(stringResource(R.string.home_interrupted_discard_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDiscard() }) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }
}
