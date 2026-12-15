// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.ui.theme.ChampagneGold
import com.pulsetask.app.ui.theme.PulseTaskLayout
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal data class DailyProgress(val completed: Int, val remaining: Int) {
    val fraction: Float
        get() = if (completed + remaining == 0) 0f else completed.toFloat() / (completed + remaining)
}

internal fun dailyProgress(tasks: List<Task>, completedIds: Set<Int>, startOfDay: Long): DailyProgress {
    var completed = 0
    var remaining = 0
    for (task in tasks) {
        val done = if (task.recurrenceType == "ONE_SHOT") task.lastDoneAt >= startOfDay && task.lastDoneAt > 0
        else task.id in completedIds
        if (done) completed++
        else if (TaskRules.isDueToday(task, startOfDay)) remaining++
    }
    return DailyProgress(completed, remaining)
}

private val dashboardDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

@Composable
internal fun DashboardSummary(dayStart: Long, progress: DailyProgress, onToday: () -> Unit) {
    val date = remember(dayStart) { DateLogic.localDate(dayStart).format(dashboardDate) }
    val palette = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PulseTaskLayout.pagePadding, vertical = 8.dp),
        onClick = onToday,
        enabled = progress.remaining > 0,
        shape = MaterialTheme.shapes.large,
        color = palette.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(date, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (progress.completed + progress.remaining > 0) Text(stringResource(R.string.dashboard_percent, (progress.fraction * 100).roundToInt()),
                    color = palette.tertiary, style = MaterialTheme.typography.titleMedium)
                if (progress.remaining > 0) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = palette.primary)
            }
            if (progress.completed + progress.remaining == 0) {
                Text("No tasks due today", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                return@Column
            }
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth(),
                color = ChampagneGold, trackColor = palette.surfaceContainerHighest)
            Text(stringResource(R.string.dashboard_progress, progress.completed, progress.remaining),
                style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        }
    }
}
