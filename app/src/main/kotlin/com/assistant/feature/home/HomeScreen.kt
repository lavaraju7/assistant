package com.assistant.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.domain.practice.PendingAnalysis
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.ui.components.ModelStatusChip
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.theme.VaagmiTokens

/** Everything Home can do, so [HomeContent] can be drawn from a plain state in tests. */
class HomeActions(
    val onNavigateToModels: () -> Unit = {},
    val onNavigateToSettings: () -> Unit = {},
    val onNavigateToProfile: () -> Unit = {},
    val onNavigateToProgress: () -> Unit = {},
    val onOpenPriorities: () -> Unit = {},
    /** Starts an activity offered anywhere on Home. */
    val onStartActivity: (PracticeActivity) -> Unit = {},
    /** Starts today's suggestion; remembered as started from it (PLAN.md U6b). */
    val onStartRecommended: (PracticeActivity) -> Unit = {},
    val onOpenPlan: () -> Unit = {},
    val onOpenBaseline: () -> Unit = {},
    val onOpenStories: () -> Unit = {},
    val onOpenFeedback: (recordingId: String) -> Unit = {},
    val onContinueSession: (Session) -> Unit = {},
    val onAnalyseInterruptedTake: (audioFileName: String) -> Unit = {},
    val onDiscardInterruptedTake: (PendingAnalysis) -> Unit = {},
    val onNotToday: () -> Unit = {},
    val onSomethingElse: () -> Unit = {},
    val onUndoNotToday: () -> Unit = {}
)

/**
 * Home (SPEC.md H9, DESIGN-SPEC.md 6.1): the greeting and model status, then one main card for the
 * current state (A starting point, B today's practice towards the weekly objective, C done for
 * today), learning progress beside it, and upcoming practice below. One primary button per state.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToModels: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToProgress: () -> Unit,
    onOpenPriorities: () -> Unit,
    onStartActivity: (PracticeActivity) -> Unit,
    onOpenPlan: () -> Unit = {},
    onOpenBaseline: () -> Unit = {},
    onOpenStories: () -> Unit = {},
    onContinueSession: (Session) -> Unit,
    modifier: Modifier = Modifier,
    onAnalyseInterruptedTake: (audioFileName: String) -> Unit = {},
    onOpenFeedback: (recordingId: String) -> Unit = {},
    engagement: @Composable () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Each time Home is shown: a take analysed meanwhile is no longer offered (PLAN.md U2d).
    LaunchedEffect(Unit) { viewModel.refreshInterruptedTakes() }
    HomeContent(
        state = uiState,
        modifier = modifier,
        engagement = engagement,
        actions = HomeActions(
            onNavigateToModels = onNavigateToModels,
            onNavigateToSettings = onNavigateToSettings,
            onNavigateToProfile = onNavigateToProfile,
            onNavigateToProgress = onNavigateToProgress,
            onOpenPriorities = onOpenPriorities,
            onStartActivity = onStartActivity,
            onStartRecommended = { activity ->
                viewModel.activityStarted(activity)
                onStartActivity(activity)
            },
            onOpenPlan = onOpenPlan,
            onOpenBaseline = onOpenBaseline,
            onOpenStories = onOpenStories,
            onOpenFeedback = onOpenFeedback,
            onContinueSession = onContinueSession,
            onAnalyseInterruptedTake = onAnalyseInterruptedTake,
            onDiscardInterruptedTake = viewModel::discardInterruptedTake,
            onNotToday = viewModel::notToday,
            onSomethingElse = viewModel::somethingElse,
            onUndoNotToday = viewModel::undoNotToday
        )
    )
}

@Composable
fun HomeContent(
    state: HomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    /** The weekly summary and milestones, under the main card so they never push it down. */
    engagement: @Composable () -> Unit = {}
) {
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val expanded = maxWidth >= 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .readableContentWidth()
                .padding(horizontal = VaagmiTokens.Space4, vertical = VaagmiTokens.Space4),
            verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)
        ) {
            HomeHeader(state, expanded, actions)
            if (state.stage == HomeStage.LOADING) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                return@Column
            }
            // A recording whose analysis was cut short comes first: it is the user's work (U2d).
            state.interruptedTakes.firstOrNull()?.let { take ->
                InterruptedTakeCard(
                    startedAt = take.startedAt,
                    neverAnalysed = take.neverAnalysed,
                    onAnalyse = { actions.onAnalyseInterruptedTake(take.audioFileName) },
                    onDiscard = { actions.onDiscardInterruptedTake(take) }
                )
            }
            if (state.isFirstTime) SetupCard(actions.onOpenPriorities)

            if (expanded) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space5)) {
                    Column(Modifier.weight(0.62f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
                        MainCard(state, actions)
                    }
                    Column(Modifier.weight(0.38f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
                        LearningProgressCard(state, actions.onNavigateToProgress)
                    }
                }
            } else {
                MainCard(state, actions)
                LearningProgressSection(state, actions.onNavigateToProgress)
            }
            engagement()
            UpcomingSection(state, expanded, actions)
            SecondaryLinks(state, actions)
        }
    }
}

/** The card for the current state; each state has exactly one primary button. */
@Composable
private fun MainCard(state: HomeUiState, actions: HomeActions) {
    when (state.stage) {
        HomeStage.BASELINE -> BaselineMainCard(state.baseline, actions.onOpenBaseline)
        HomeStage.DONE -> DoneCard(state, actions)
        HomeStage.PLAN -> if (state.restDay) RestDayCard(actions.onUndoNotToday) else TodayCard(state, actions)
        HomeStage.LOADING -> Unit
    }
}

@Composable
private fun HomeHeader(state: HomeUiState, expanded: Boolean, actions: HomeActions) {
    val chip: @Composable () -> Unit = {
        if (state.stage != HomeStage.LOADING) {
            ModelStatusChip(speech = state.speechModel, ai = state.aiModel, onSetUp = actions.onNavigateToModels)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                greetingText(state.greeting, state.userName),
                style = if (expanded) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            if (expanded) {
                chip()
            } else {
                // On a phone there is no rail, so the header keeps Profile and Settings (DESIGN-SPEC.md 3).
                IconButton(onClick = actions.onNavigateToProfile) {
                    Icon(Icons.Outlined.Person, contentDescription = stringResource(R.string.resource_profile))
                }
                IconButton(onClick = actions.onNavigateToSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
                }
            }
        }
        if (!expanded) chip()
    }
}

@Composable
private fun greetingText(greeting: Greeting, name: String): String {
    if (name.isBlank()) return stringResource(R.string.home_greeting_no_name)
    return stringResource(
        when (greeting) {
            Greeting.MORNING -> R.string.home_greeting_morning
            Greeting.AFTERNOON -> R.string.home_greeting_afternoon
            Greeting.EVENING -> R.string.home_greeting_evening
        },
        name
    )
}
