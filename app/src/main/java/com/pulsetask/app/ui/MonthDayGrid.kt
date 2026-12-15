// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R

@Composable
internal fun MonthDayGrid(selected: Int, onToggle: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0 until 4) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 7) {
                    val day = row * 7 + col + 1
                    DayCell(
                        day = day, isSelected = (selected shr day) and 1 == 1,
                        isDimmed = false, modifier = Modifier.weight(1f)
                    ) { onToggle(1 shl day) }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(29, 30, 31).forEach { day ->
                DayCell(
                    day = day, isSelected = (selected shr day) and 1 == 1,
                    isDimmed = true, modifier = Modifier.weight(1f)
                ) { onToggle(1 shl day) }
            }
            val isLastSelected = selected and 1 == 1
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(4f).aspectRatio(4f)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        if (isLastSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable { onToggle(1) }
            ) {
                Text(
                    text = stringResource(R.string.month_last_day),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = if (isLastSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DayCell(day: Int, isSelected: Boolean, isDimmed: Boolean,
                    modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1f).clip(CircleShape)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
    ) {
        Text(
            text  = day.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isDimmed   -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                else       -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
