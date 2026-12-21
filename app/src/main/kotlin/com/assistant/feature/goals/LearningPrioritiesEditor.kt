package com.assistant.feature.goals

import com.assistant.ui.components.FlatCard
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
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.common.FocusArea
import com.assistant.ui.descriptionRes
import com.assistant.ui.titleRes

/** Everything a learning-priorities editor can change; the owning view model applies it. */
interface LearningPrioritiesActions {
    fun onAreaEnabledChanged(area: FocusArea, enabled: Boolean)
    fun onAreaShareChanged(area: FocusArea, percent: Int)
    fun onObjectiveChanged(objective: LearningObjective, selected: Boolean)
    fun onPreferredMinutesChanged(area: FocusArea, minutes: Int)
}

@StringRes
fun LearningObjective.labelRes(): Int = when (this) {
    LearningObjective.STRUCTURE_ANSWERS -> R.string.objective_structure_answers
    LearningObjective.EXPLAIN_SIMPLY -> R.string.objective_explain_simply
    LearningObjective.TELL_STORIES -> R.string.objective_tell_stories
    LearningObjective.SPEAK_CLEARLY -> R.string.objective_speak_clearly
    LearningObjective.SOUND_NATURAL -> R.string.objective_sound_natural
}

/**
 * Stateless editor for SPEC.md CC1, shared by onboarding and the Learning priorities screen.
 * Each enabled area has its own share slider; the domain rebalances the others to keep 100%.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningPrioritiesEditor(
    preferences: LearningPreferences,
    actions: LearningPrioritiesActions,
    modifier: Modifier = Modifier
) {
    val enabledCount = preferences.areas.count { it.enabled }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (pref in preferences.areas) {
            // The last enabled area cannot be turned off (the domain refuses it); say why.
            val locked = pref.enabled && enabledCount == 1
            AreaCard(
                area = pref.area,
                enabled = pref.enabled,
                locked = locked,
                onToggle = { actions.onAreaEnabledChanged(pref.area, !pref.enabled) }
            )
        }
        if (enabledCount == 1) {
            Text(
                text = stringResource(R.string.priorities_one_area_required),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(stringResource(R.string.priorities_split_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (enabledCount > 1) {
            Text(
                text = stringResource(R.string.priorities_split_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val maxShare = LearningPreferences.MAX_WEIGHT - LearningPreferences.MIN_ENABLED_WEIGHT * (enabledCount - 1)
            for (pref in preferences.areas.filter { it.enabled }) {
                Text(
                    stringResource(R.string.priorities_split_value, stringResource(pref.area.titleRes), pref.weightPercent),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = pref.weightPercent.toFloat(),
                    onValueChange = { actions.onAreaShareChanged(pref.area, it.toInt()) },
                    valueRange = LearningPreferences.MIN_ENABLED_WEIGHT.toFloat()..maxShare.toFloat(),
                    steps = (maxShare - LearningPreferences.MIN_ENABLED_WEIGHT) / LearningPreferences.WEIGHT_STEP - 1
                )
            }
        } else {
            Text(
                text = stringResource(R.string.priorities_split_single),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(stringResource(R.string.priorities_objectives_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        for (objective in LearningObjective.entries.filter { preferences.forArea(it.area).enabled }) {
            val selected = objective in preferences.forArea(objective.area).objectives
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
        for (pref in preferences.areas.filter { it.enabled }) {
            Text(stringResource(pref.area.titleRes), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (minutes in LearningPreferences.ALLOWED_MINUTES) {
                    FilterChip(
                        selected = pref.preferredMinutes == minutes,
                        onClick = { actions.onPreferredMinutesChanged(pref.area, minutes) },
                        label = { Text(stringResource(R.string.priorities_minutes_value, minutes)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AreaCard(area: FocusArea, enabled: Boolean, locked: Boolean, onToggle: () -> Unit) {
    FlatCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !locked, role = Role.Checkbox, onClick = onToggle),
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(area.titleRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(area.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Checkbox(checked = enabled, onCheckedChange = null, enabled = !locked)
        }
    }
}
