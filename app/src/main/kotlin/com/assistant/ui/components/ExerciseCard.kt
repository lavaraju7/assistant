package com.assistant.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.assistant.domain.model.ModelRole
import com.assistant.ui.theme.VaagmiTokens
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.ActivityProgress
import com.assistant.domain.practice.PracticeActivity
import com.assistant.ui.labelRes
import com.assistant.ui.titleRes

/**
 * One exercise, drawn the same way wherever it is listed (PLAN.md U4b, DESIGN-SPEC.md 6.2): one
 * [KindTag] saying why it is offered, its title, a line on what it is for, the area, length,
 * difficulty and situation, and where the user stands with it (new, due for revision, or done and
 * when). [extra] holds what only one screen has, such as the reason it was recommended. An exercise
 * whose model is missing says which and offers [onSetUp] instead of a start that would fail.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseCard(
    activity: PracticeActivity,
    kind: PracticeKind,
    area: FocusArea,
    minutes: Int,
    progress: ActivityProgress,
    nowMs: Long,
    missingRoles: Set<ModelRole>,
    onStart: () -> Unit,
    onSetUp: () -> Unit,
    modifier: Modifier = Modifier,
    /** False in a long list that already shows one model status chip: a card then only says what it needs. */
    showSetUpAction: Boolean = true,
    extra: @Composable () -> Unit = {}
) {
    VCard(modifier = modifier.fillMaxWidth().testTag(EXERCISE_CARD_TAG), compact = true) {
        KindTag(kind)
        Text(activity.title, style = MaterialTheme.typography.titleMedium)
        if (activity.description.isNotBlank()) {
            Text(activity.description, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(
            text = stringResource(
                R.string.exercise_card_meta,
                stringResource(area.titleRes), minutes,
                stringResource(activity.difficulty.labelRes), stringResource(activity.situation.labelRes)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Where the user stands, in words; the tag above already says why it is offered.
        val days = progress.daysSince(nowMs)
        Text(
            text = listOfNotNull(
                stringResource(progress.status.labelRes),
                days?.let { if (it == 0) stringResource(R.string.exercise_card_today) else pluralStringResource(R.plurals.exercise_card_days_ago, it, it) }
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        extra()
        if (missingRoles.isEmpty()) {
            SecondaryButton(text = stringResource(R.string.drills_start_minutes, minutes), onClick = onStart, icon = Icons.Outlined.PlayArrow)
        } else {
            MissingModelLine(missingRoles, onSetUp, showSetUpAction = showSetUpAction)
        }
    }
}

/** Test tag on every exercise card, so a test can count cards and their tags. */
const val EXERCISE_CARD_TAG = "exercise_card"

/** Says which model an exercise needs, with a link to set it up (DESIGN-SPEC.md 6.2). */
@Composable
fun MissingModelLine(missingRoles: Set<ModelRole>, onSetUp: () -> Unit, modifier: Modifier = Modifier, showSetUpAction: Boolean = true) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            missingModelText(missingRoles),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (showSetUpAction) {
            TextButton(onClick = onSetUp, modifier = Modifier.heightIn(min = VaagmiTokens.MinTouchTarget)) {
                Text(stringResource(R.string.ds_models_set_up), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** "Needs the AI model" or "Needs the speech model": the capability, never a model name (hard rule 10). */
@Composable
fun missingModelText(missingRoles: Set<ModelRole>): String {
    val ai = ModelRole.CHAT in missingRoles || ModelRole.CHAT_FALLBACK in missingRoles
    val speech = missingRoles.any { it != ModelRole.CHAT && it != ModelRole.CHAT_FALLBACK }
    return stringResource(
        when {
            ai && speech -> R.string.needs_speech_and_ai_models
            ai -> R.string.needs_ai_model
            else -> R.string.needs_speech_model
        }
    )
}
