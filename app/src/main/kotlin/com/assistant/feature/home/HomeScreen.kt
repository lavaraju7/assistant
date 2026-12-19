package com.assistant.feature.home

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.CombinedProgress
import com.assistant.domain.learning.PracticeStats
import com.assistant.domain.learning.ProgressOverview
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.AreaProgress
import com.assistant.ui.titleRes
import com.assistant.domain.model.ModelReadiness
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.feature.goals.labelRes
import com.assistant.ui.components.BandRing
import com.assistant.ui.components.GradientHeroHeader
import com.assistant.ui.components.formatBand
import com.assistant.ui.components.PillChip
import com.assistant.ui.components.PracticeStatsRow
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.theme.AssistantGradients
import java.text.DateFormat
import java.util.Date

/**
 * Home (M10 Task 9, SPEC.md H9): header and model status, today's practice, progress,
 * continue learning. Practice modes and resources live on the Practice tab (decision 28).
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
    onAnalyseInterruptedTake: (audioFileName: String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Each time Home is shown: a take analysed meanwhile is no longer offered (PLAN.md U2d).
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refreshInterruptedTakes() }

    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        HomeHeader(
            state = uiState,
            onNavigateToProfile = onNavigateToProfile,
            onNavigateToSettings = onNavigateToSettings,
            onNavigateToModels = onNavigateToModels
        )
        if (uiState.isLoading) return@Column

        Column(
            modifier = Modifier
                .readableContentWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // A recording whose analysis was cut short comes first: it is the user's work (U2d).
            uiState.interruptedTakes.firstOrNull()?.let { take ->
                InterruptedTakeCard(
                    startedAt = take.startedAt,
                    neverAnalysed = take.neverAnalysed,
                    onAnalyse = { onAnalyseInterruptedTake(take.audioFileName) },
                    onDiscard = { viewModel.discardInterruptedTake(take) }
                )
            }
            if (uiState.isFirstTime) SetupCard(onOpenPriorities)
            // Today first (P3.5, HP1): the pick, the rest of today's plan, the weaknesses; the
            // baseline card appears only when it is needed (start, continue, repeat due).
            if (uiState.restDay) {
                RestDayCard(onUndo = viewModel::undoNotToday)
            } else {
                uiState.recommendation?.let {
                    TodayCard(
                        result = it,
                        onStart = { activity ->
                            viewModel.activityStarted(activity)
                            onStartActivity(activity)
                        },
                        onNotToday = viewModel::notToday,
                        onSomethingElse = viewModel::somethingElse
                    )
                }
                val upNextId = ((uiState.recommendation as? com.assistant.domain.learning.RecommendationResult.Recommended)
                    ?.recommendation?.activity?.id)
                uiState.todayPlan?.let { TodayPlanCard(it, upNextId, onOpenPlan) }
            }
            if (uiState.reviewsWaiting > 0) {
                Text(
                    pluralStringResource(R.plurals.home_reviews_waiting, uiState.reviewsWaiting, uiState.reviewsWaiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            uiState.weaknessPlan?.let { HomeWeaknessCard(it, onOpenPlan) }
            BaselineCard(uiState.baseline, uiState.baselineRepeatDue, onOpenBaseline)
            StoriesRow(onOpenStories)

            if (uiState.showProgress) {
                uiState.progress?.let { ProgressSection(it, uiState.stats, onNavigateToProgress) }
            }

            uiState.continueSession?.let { ContinueCard(it, onContinueSession) }
        }
    }
    // Drawn over the scrolling content so the white status-bar icons always sit on the gradient.
    com.assistant.ui.components.StatusBarScrim()
    }
}

private val PinkAccent = Color(0xFFE0569B)

@Composable
private fun HomeHeader(
    state: HomeUiState,
    onNavigateToProfile: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToModels: () -> Unit
) {
    val readiness = state.modelAvailability.readiness
    // SPEC.md H8: never a general "ready" sign while a required model is missing.
    val modelReady = readiness != ModelReadiness.MISSING
    GradientHeroHeader(brush = AssistantGradients.brand, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.readableContentWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greetingText(state.greeting, state.userName),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.home_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
                IconButton(onClick = onNavigateToProfile) {
                    Icon(Icons.Default.Person, contentDescription = stringResource(R.string.resource_profile), tint = Color.White)
                }
                IconButton(onClick = onNavigateToSettings) {
                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title), tint = Color.White)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PillChip(
                    text = stringResource(R.string.offline_badge),
                    containerColor = Color.White.copy(alpha = 0.18f),
                    contentColor = Color.White
                )
                if (modelReady && state.chatModelName != null) {
                    PillChip(
                        text = stringResource(R.string.home_local_model, state.chatModelName),
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.10f), MaterialTheme.shapes.large)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (modelReady) Icons.Default.CheckCircle else Icons.Default.Warning, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        when (readiness) {
                            ModelReadiness.LOADED -> R.string.home_status_loaded
                            ModelReadiness.INSTALLED_NOT_LOADED -> R.string.home_status_installed
                            ModelReadiness.MISSING -> missingModelsText(state.modelAvailability.missingRoles)
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                if (!modelReady) {
                    Button(onClick = onNavigateToModels) { Text(stringResource(R.string.action_models)) }
                }
            }
        }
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

@Composable
private fun SetupCard(onOpenPriorities: () -> Unit) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = PinkAccent)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_setup_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.home_setup_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Button(onClick = onOpenPriorities) { Text(stringResource(R.string.home_setup_action)) }
        }
    }
}

/** Invites the first baseline, resumes one under way, or offers the repeat four weeks on (P3.1). Nothing once a recent one is done. */
@Composable
private fun BaselineCard(baseline: com.assistant.domain.baseline.BaselineProgress, repeatDue: Boolean, onOpen: () -> Unit) {
    val (title, body) = when {
        baseline.isInProgress -> R.string.home_baseline_continue to stringResource(R.string.home_baseline_continue_desc, baseline.doneCount, com.assistant.domain.baseline.BaselineTasks.ALL.size, baseline.minutesLeft)
        !baseline.hasCompletedRound -> R.string.home_baseline_start to stringResource(R.string.home_baseline_start_desc)
        repeatDue -> R.string.home_baseline_repeat to stringResource(R.string.home_baseline_repeat_desc)
        else -> return
    }
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun RestDayCard(onUndo: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(stringResource(R.string.home_rest_day_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.home_rest_day_body), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onUndo) { Text(stringResource(R.string.home_rest_day_undo)) }
        }
    }
}

@Composable
private fun TodayCard(
    result: RecommendationResult,
    onStart: (PracticeActivity) -> Unit,
    onNotToday: () -> Unit,
    onSomethingElse: () -> Unit
) {
    // Flat card: an elevated card's shadow shows through this translucent colour (seen on device).
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = PinkAccent.copy(alpha = 0.14f))
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = PinkAccent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.home_today_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = PinkAccent)
                }
                if (result is RecommendationResult.Recommended && result.recommendation.reason !is RecommendationReason.StartingPoint) {
                    PillChip(stringResource(R.string.home_today_personalised), containerColor = PinkAccent.copy(alpha = 0.18f), contentColor = PinkAccent)
                }
            }
            Spacer(Modifier.height(10.dp))
            when (result) {
                is RecommendationResult.Recommended -> RecommendedBody(result, onStart, onNotToday, onSomethingElse)
                is RecommendationResult.NothingEligible -> Text(
                    stringResource(if (result.missingRoles.isNotEmpty()) R.string.home_today_none_missing else R.string.home_today_none),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun RecommendedBody(
    result: RecommendationResult.Recommended,
    onStart: (PracticeActivity) -> Unit,
    onNotToday: () -> Unit,
    onSomethingElse: () -> Unit
) {
    val rec = result.recommendation
    Text(rec.activity.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    DetailLine(stringResource(R.string.home_today_area, stringResource(rec.area.titleRes)))
    focusName(rec)?.let { DetailLine(stringResource(R.string.home_today_focus, it)) }
    DetailLine(reasonText(rec.reason))
    DetailLine(stringResource(R.string.home_today_minutes, rec.estimatedMinutes))
    result.blocked?.let {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.home_today_blocked, it.activity.title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Spacer(Modifier.height(14.dp))
    Button(onClick = { onStart(rec.activity) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.home_today_start))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onNotToday) { Text(stringResource(R.string.home_today_not_today)) }
        TextButton(onClick = onSomethingElse) { Text(stringResource(R.string.home_today_something_else)) }
    }
}

@Composable
private fun DetailLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))
}

@Composable
private fun ProgressSection(progress: ProgressOverview, stats: PracticeStats, onOpen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_progress_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = onOpen) { Text(stringResource(R.string.home_progress_details)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val combined = progress.combined as? CombinedProgress.Shown
            BandRing(stringResource(R.string.home_progress_overall), combined?.level, Modifier.weight(1f), onClick = onOpen)
            for (area in progress.areas.take(2)) {
                BandRing(stringResource(area.area.titleRes), area.levelIfEnabled(), Modifier.weight(1f), onClick = onOpen)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (area in progress.areas.drop(2)) {
                BandRing(stringResource(area.area.titleRes), area.levelIfEnabled(), Modifier.weight(1f), onClick = onOpen)
            }
            Spacer(Modifier.weight(1f))
        }
        Text(stringResource(R.string.home_progress_ai_label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if ((progress.combined as? CombinedProgress.Shown)?.isProvisional == true) {
            Text(stringResource(R.string.home_progress_provisional), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PracticeStatsRow(stats)
    }
}

private fun AreaProgress.levelIfEnabled(): Double? = if (enabled) level else null

@Composable
private fun ContinueCard(session: Session, onContinue: (Session) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.home_continue_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onContinue(session) }
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = PinkAccent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_continue_chat),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        stringResource(R.string.home_continue_last, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(session.endedAt ?: session.startedAt))),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null)
            }
        }
    }
}

/** Names what is missing, so the user knows which capability needs setting up (UX audit 3.2). */
@androidx.annotation.StringRes
private fun missingModelsText(missing: Set<com.assistant.domain.model.ModelRole>): Int {
    val speech = com.assistant.domain.model.ModelRole.ASR in missing
    val chat = com.assistant.domain.model.ModelRole.CHAT in missing
    return when {
        speech && chat -> R.string.home_status_no_speech_no_chat
        speech -> R.string.home_status_no_speech
        else -> R.string.home_status_no_model
    }
}

/** A recording the app closed on during analysis (PLAN.md U2d): analyse it, or delete it after asking. */
@Composable
private fun InterruptedTakeCard(startedAt: Long, neverAnalysed: Boolean, onAnalyse: () -> Unit, onDiscard: () -> Unit) {
    var confirmDiscard by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val date = androidx.compose.runtime.remember(startedAt) { com.assistant.ui.components.formatListDateTime(startedAt) }
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.home_interrupted_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Text(
                text = stringResource(if (neverAnalysed) R.string.home_not_analysed_body else R.string.home_interrupted_body, date),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                androidx.compose.material3.TextButton(onClick = { confirmDiscard = true }) {
                    Text(stringResource(R.string.home_interrupted_discard))
                }
                androidx.compose.material3.Button(onClick = onAnalyse) {
                    Text(stringResource(R.string.home_interrupted_analyse))
                }
            }
        }
    }
    if (confirmDiscard) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.home_interrupted_discard_title)) },
            text = { Text(stringResource(R.string.home_interrupted_discard_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDiscard = false; onDiscard() }) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}
