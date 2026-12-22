package com.assistant.feature.onboarding

import com.assistant.ui.components.FlatCard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.assistant.domain.speech.DictationFit
import com.assistant.ui.components.DictationMic
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.ui.components.ScreenTopBar
import com.assistant.ui.components.BrandMark
import com.assistant.ui.components.IconBadge
import com.assistant.ui.components.readableContentWidth
import com.assistant.ui.components.VButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onFinished: (com.assistant.domain.setup.AfterSetup) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = stringResource(R.string.app_name),
                onBack = if (uiState.step > 1) ({ viewModel.previousStep() }) else null,
                // Nothing to open yet: the profile is made in this flow.
                showProfile = false,
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        // Each step opens at its top, and Continue stays above the keyboard (U0 findings 3 and 4).
        val scrollState = rememberScrollState()
        LaunchedEffect(uiState.step) { scrollState.scrollTo(0) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .readableContentWidth()
                    .padding(horizontal = 24.dp)
                    .verticalScroll(scrollState)
            ) {
                LinearProgressIndicator(
                    progress = { uiState.step / LAST_STEP.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                )

                AnimatedContent(targetState = uiState.step, label = "OnboardingStep") { step ->
                    when (step) {
                        1 -> WelcomeStep()
                        2 -> ProfileStep(
                            name = uiState.name,
                            goals = uiState.goals,
                            onNameChanged = viewModel::onNameChanged,
                            onGoalsChanged = viewModel::onGoalsChanged
                        )
                        3 -> AboutStep(profile = uiState.about, actions = viewModel)
                        4 -> PrioritiesStep(preferences = uiState.priorities, actions = viewModel)
                        else -> ModelGuideStep()
                    }
                }
                if (uiState.step == LAST_STEP) {
                    // Setup ends by choosing a first step (PLAN.md U1e); models can still be installed later.
                    // These sit in the scrolling content, so the model list and its Install button are not
                    // squeezed into what is left above three pinned buttons (found on the tablet, 2026-12-21).
                    FinishButtons(
                        onBaseline = { viewModel.completeOnboarding { onFinished(com.assistant.domain.setup.AfterSetup.BASELINE) } },
                        onFirstExercise = { viewModel.completeOnboarding { onFinished(com.assistant.domain.setup.AfterSetup.FIRST_EXERCISE) } },
                        onHome = { viewModel.completeOnboarding { onFinished(com.assistant.domain.setup.AfterSetup.HOME) } }
                    )
                }
            }

            if (uiState.step < LAST_STEP) {
                Column(
                    modifier = Modifier
                        .readableContentWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 8.dp, bottom = 24.dp)
                ) {
                    VButton(
                        onClick = { viewModel.nextStep() },
                        enabled = when (uiState.step) {
                            2 -> uiState.canProceed
                            4 -> uiState.priorities.isValid
                            else -> true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.onboarding_continue))
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishButtons(onBaseline: () -> Unit, onFirstExercise: () -> Unit, onHome: () -> Unit) {
    Column(modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)) {
        VButton(onClick = onBaseline, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_take_starting_check))
        }
        androidx.compose.material3.OutlinedButton(
            onClick = onFirstExercise,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text(stringResource(R.string.onboarding_first_exercise))
        }
        androidx.compose.material3.TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_get_started))
        }
    }
}

/** Welcome, profile, about your English, learning priorities, model guide. */

@Composable
private fun AboutStep(
    profile: com.assistant.domain.profile.CommunicationProfile,
    actions: com.assistant.feature.profile.CommunicationProfileActions
) {
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            text = stringResource(R.string.about_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.about_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        com.assistant.feature.profile.CommunicationProfileEditor(profile = profile, actions = actions)
    }
}

@Composable
private fun PrioritiesStep(
    preferences: com.assistant.domain.learning.LearningPreferences,
    actions: com.assistant.feature.goals.LearningPrioritiesActions
) {
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            text = stringResource(R.string.priorities_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.priorities_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        com.assistant.feature.goals.LearningPrioritiesEditor(preferences = preferences, actions = actions)
    }
}

@Composable
private fun WelcomeStep() {
    Column(
        modifier = Modifier.padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BrandMark(size = 112.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.app_tagline),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.app_promise),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        FlatCard(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.network_isolated),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.onboarding_privacy_promise),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun ProfileStep(
    name: String,
    goals: String,
    onNameChanged: (String) -> Unit,
    onGoalsChanged: (String) -> Unit
) {
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            text = stringResource(R.string.onboarding_profile_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = name,
            onValueChange = onNameChanged,
            label = { Text(stringResource(R.string.onboarding_name_label)) },
            trailingIcon = { DictationMic("onboarding_name", name, onNameChanged, fit = DictationFit.LINE) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = goals,
            onValueChange = onGoalsChanged,
            label = { Text(stringResource(R.string.onboarding_goals_label)) },
            trailingIcon = { DictationMic("onboarding_goals", goals, onGoalsChanged) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5
        )
    }
}

@Composable
private fun ModelGuideStep() {
    Column(modifier = Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        IconBadge(icon = Icons.Default.CheckCircle, size = 56.dp)
        Text(
            text = stringResource(R.string.onboarding_you_are_ready),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.onboarding_to_preserve_your_complete_privacy),
            style = MaterialTheme.typography.bodyMedium
        )
        com.assistant.feature.setup.SetupPanel(installIsPrimary = false)
    }
}
