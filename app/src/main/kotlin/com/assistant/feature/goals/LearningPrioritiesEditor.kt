package com.assistant.feature.goals

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningTrack

/** Everything a learning-priorities editor can change; the owning view model applies it. */
interface LearningPrioritiesActions {
    fun onTrackEnabledChanged(track: LearningTrack, enabled: Boolean)
    fun onCommunicationShareChanged(percent: Int)
    fun onObjectiveChanged(objective: LearningObjective, selected: Boolean)
    fun onPreferredMinutesChanged(track: LearningTrack, minutes: Int)
}

@StringRes
fun LearningTrack.titleRes(): Int = when (this) {
    LearningTrack.COMMUNICATION -> R.string.priorities_track_communication
    LearningTrack.INTERVIEW -> R.string.priorities_track_interview
}

@StringRes
private fun LearningTrack.descriptionRes(): Int = when (this) {
    LearningTrack.COMMUNICATION -> R.string.priorities_track_communication_desc
    LearningTrack.INTERVIEW -> R.string.priorities_track_interview_desc
}

@StringRes
fun LearningObjective.labelRes(): Int = when (this) {
    LearningObjective.SPEAK_CLEARLY -> R.string.objective_speak_clearly
    LearningObjective.STRUCTURE_ANSWERS -> R.string.objective_structure_answers
    LearningObjective.TECHNICAL_INTERVIEWS -> R.string.objective_technical_interviews
    LearningObjective.BEHAVIOURAL_STORIES -> R.string.objective_behavioural_stories
    LearningObjective.REAL_WORLD_SCENARIOS -> R.string.objective_real_world_scenarios
}

/**
 * Stateless editor for SPEC.md H1, shared by onboarding and the Learning priorities screen.
 * The split edits only the Communication share; the domain gives Interview the rest.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningPrioritiesEditor(
    preferences: LearningPreferences,
    actions: LearningPrioritiesActions,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (pref in preferences.tracks) {
            val bothOn = preferences.tracks.all { it.enabled }
            // The last enabled track cannot be turned off (the domain refuses it); say why.
            val locked = pref.enabled && !bothOn
            TrackCard(
                track = pref.track,
                enabled = pref.enabled,
                locked = locked,
                onToggle = { actions.onTrackEnabledChanged(pref.track, !pref.enabled) }
            )
        }
        if (preferences.tracks.count { it.enabled } == 1) {
            Text(
                text = stringResource(R.string.priorities_one_track_required),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(stringResource(R.string.priorities_split_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (preferences.tracks.all { it.enabled }) {
            Text(
                text = stringResource(R.string.priorities_split_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Each label gets half the width so long track names wrap instead of running together.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        R.string.priorities_split_value,
                        stringResource(LearningTrack.COMMUNICATION.titleRes()),
                        preferences.communication.weightPercent
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(
                        R.string.priorities_split_value,
                        stringResource(LearningTrack.INTERVIEW.titleRes()),
                        preferences.interview.weightPercent
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            Slider(
                value = preferences.communication.weightPercent.toFloat(),
                onValueChange = { actions.onCommunicationShareChanged(it.toInt()) },
                valueRange = LearningPreferences.MIN_ENABLED_WEIGHT.toFloat()..
                    (LearningPreferences.MAX_WEIGHT - LearningPreferences.MIN_ENABLED_WEIGHT).toFloat(),
                steps = (LearningPreferences.MAX_WEIGHT - 2 * LearningPreferences.MIN_ENABLED_WEIGHT) /
                    LearningPreferences.WEIGHT_STEP - 1
            )
        } else {
            Text(
                text = stringResource(R.string.priorities_split_single),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(stringResource(R.string.priorities_objectives_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        for (objective in LearningObjective.entries.filter { preferences.forTrack(it.track).enabled }) {
            val selected = objective in preferences.forTrack(objective.track).objectives
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Checkbox) { actions.onObjectiveChanged(objective, !selected) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = selected, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(objective.labelRes()), style = MaterialTheme.typography.bodyMedium)
            }
        }

        Text(stringResource(R.string.priorities_minutes_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        for (pref in preferences.tracks.filter { it.enabled }) {
            Text(stringResource(pref.track.titleRes()), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (minutes in LearningPreferences.ALLOWED_MINUTES) {
                    FilterChip(
                        selected = pref.preferredMinutes == minutes,
                        onClick = { actions.onPreferredMinutesChanged(pref.track, minutes) },
                        label = { Text(stringResource(R.string.priorities_minutes_value, minutes)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackCard(track: LearningTrack, enabled: Boolean, locked: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !locked, role = Role.Checkbox, onClick = onToggle),
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(track.titleRes()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(track.descriptionRes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Checkbox(checked = enabled, onCheckedChange = null, enabled = !locked)
        }
    }
}
