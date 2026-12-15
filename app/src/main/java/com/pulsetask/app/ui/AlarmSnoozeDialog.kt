// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R
import com.pulsetask.app.notification.AlarmSnooze

@Composable
internal fun AlarmSnoozeDialog(initialMinutes: Int, onDismiss: () -> Unit, ringing: Boolean = false, onConfirm: (Int) -> Unit) {
    var hours by rememberSaveable { mutableStateOf((initialMinutes / 60).toString()) }
    var minutes by rememberSaveable { mutableStateOf((initialMinutes % 60).toString()) }
    val duration = AlarmSnooze.customDuration(hours.ifEmpty { "0" }.toIntOrNull() ?: -1,
        minutes.ifEmpty { "0" }.toIntOrNull() ?: -1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alarm_custom_snooze)) },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(hours, { hours = it.filter(Char::isDigit).take(2) },
                    modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.alarm_snooze_input_hours)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(2) },
                    modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.alarm_snooze_input_minutes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            }
            if (duration == null) Text("Enter 1 minute to 24 hours. Minutes must be below 60.")
            else if (ringing) {
                val use24 = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
                var now by androidx.compose.runtime.remember { mutableStateOf(java.time.ZonedDateTime.now()) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    while (true) {
                        kotlinx.coroutines.delay(60_000L - Math.floorMod(System.currentTimeMillis(), 60_000L))
                        now = java.time.ZonedDateTime.now()
                    }
                }
                Text("Ring again · " + now.plusMinutes(duration.toLong()).taskStamp(use24))
            } else Text("Delay after tapping Snooze on a ringing alarm. The task date stays the same.")
            }
        },
        confirmButton = {
            TextButton(onClick = { duration?.let(onConfirm) }, enabled = duration != null) {
                Text(stringResource(R.string.btn_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}
