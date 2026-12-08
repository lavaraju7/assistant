package com.assistant.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.learning.PracticeStats

/**
 * Day streak, estimated practice time and sessions this week (decision 29), shared by Home and the
 * Progress dashboard so both always word them the same way. Time is always labelled "approx."
 */
@Composable
fun PracticeStatsRow(stats: PracticeStats, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(stats.dayStreak.toString(), stringResource(R.string.home_stat_streak), Modifier.weight(1f))
        StatTile(
            stringResource(R.string.home_stat_time, stats.estimatedPracticeMinutes / 60, stats.estimatedPracticeMinutes % 60),
            stringResource(R.string.home_stat_time_label),
            Modifier.weight(1f)
        )
        StatTile(stats.sessionsThisWeek.toString(), stringResource(R.string.home_stat_week), Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    ElevatedCard(modifier = modifier, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
