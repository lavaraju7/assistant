package com.assistant.feature.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.plan.ItemStatus
import com.assistant.domain.plan.WeaknessItem
import com.assistant.domain.plan.WeaknessPlan
import com.assistant.feature.baseline.NativeLanguageHint
import com.assistant.feature.plan.planItemTitle
import com.assistant.feature.plan.targetText
import com.assistant.feature.plan.valueText

/**
 * Baseline to now, per weakness (P3.5, HP5; SPEC.md CC11). Measured items and AI opinion are
 * separate, labelled groups (Hard Rule 5). An AI item whose skill the user's language profile
 * relates to carries "possible native-language influence": a hypothesis, never a verdict.
 */
@Composable
fun BaselineToNowCard(plan: WeaknessPlan, hint: NativeLanguageHint?) {
    val items = plan.all
    val measured = items.filter { it.measured }
    val ai = items.filterNot { it.measured }
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.prog_base_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.prog_base_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Group(R.string.prog_base_measured, null, R.string.prog_base_none_measured, measured, null)
            Group(R.string.prog_base_ai, R.string.prog_base_ai_note, R.string.prog_base_none_ai, ai, hint)
        }
    }
}

@Composable
private fun Group(titleRes: Int, noteRes: Int?, emptyRes: Int, items: List<WeaknessItem>, hint: NativeLanguageHint?) {
    Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    noteRes?.let {
        Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (items.isEmpty()) Text(stringResource(emptyRes), style = MaterialTheme.typography.bodyMedium)
    items.forEach { item ->
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(planItemTitle(item.key), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val baseline = valueText(item.kind, item.baselineValue)
            Text(
                item.current?.let { stringResource(R.string.prog_base_row, baseline, valueText(item.kind, it), targetText(item)) }
                    ?: stringResource(R.string.prog_base_row_nodata, baseline, targetText(item)),
                style = MaterialTheme.typography.bodySmall
            )
            if (item.status == ItemStatus.MASTERED) {
                Text(stringResource(R.string.prog_base_done), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
            val dimension = item.dimensionKey
            if (hint != null && dimension != null && dimension in hint.dimensionKeys) {
                Text(
                    stringResource(R.string.baseline_native_tag, hint.languageName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
