package com.assistant.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.plan.PlanSummary
import com.assistant.domain.plan.WeaknessPlan
import com.assistant.ui.components.CardTint
import com.assistant.ui.components.Overline
import com.assistant.ui.components.VCard
import java.text.DateFormat
import java.util.Date

/**
 * The top of the plan screen (design review): why the week looks the way it does. The objective is the
 * open weaknesses from the baseline with their targets, measured against stored recordings; the change
 * summary counts what moved since the last practice day. The weekly plan itself is rebuilt each day and
 * never stored, so there is no earlier plan to compare it with; the card says so rather than invent one.
 */
@Composable
fun WeeklyObjectiveCard(plan: WeaknessPlan, summary: PlanSummary, hasPractised: Boolean, modifier: Modifier = Modifier) {
    VCard(modifier = modifier.fillMaxWidth(), tint = CardTint.TEAL) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Overline(stringResource(R.string.plan_week_overline))
            Text(
                text = when {
                    summary.total == 0 -> stringResource(R.string.plan_week_none)
                    summary.open == 0 -> stringResource(R.string.plan_week_all_met)
                    else -> pluralStringResource(R.plurals.plan_week_objective, summary.open, summary.open)
                },
                style = MaterialTheme.typography.titleLarge
            )
            plan.open.forEach { item ->
                Text(
                    stringResource(R.string.plan_week_item, planItemTitle(item.key), targetText(item)),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(
                stringResource(R.string.plan_week_progress, summary.met, summary.total, summary.open),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.plan_week_from_baseline, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(plan.baselineCompletedAt))),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.plan_changed_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = when {
                    summary.hasChangeReport -> stringResource(R.string.plan_changed_counts, summary.improved, summary.slipped)
                    hasPractised -> stringResource(R.string.wp_since_no_change)
                    else -> stringResource(R.string.plan_changed_none)
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(stringResource(R.string.plan_changed_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * How a day stands: today shows what was practised out of what is planned, and a tick once all is done;
 * later days only say how much is planned, because they have not happened.
 */
@Composable
fun DayProgress(day: PlanDay, isToday: Boolean, modifier: Modifier = Modifier) {
    if (day.items.isEmpty()) return
    if (!isToday) {
        Text(
            stringResource(R.string.plan_day_planned, day.items.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (day.isComplete) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = if (day.isComplete) {
                    stringResource(R.string.plan_day_all_done)
                } else {
                    stringResource(R.string.plan_day_done_count, day.doneCount, day.items.size)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (day.isComplete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
        LinearProgressIndicator(
            progress = { day.doneCount.toFloat() / day.items.size },
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )
    }
}
