// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pulsetask.app.data.DAY_MS
import com.pulsetask.app.data.relativeDate
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun ZonedDateTime.taskStamp(use24: Boolean): String =
    format(DateTimeFormatter.ofPattern(if (use24) "EEE, MMM d, yyyy · HH:mm" else "EEE, MMM d, yyyy · h:mm a", Locale.ENGLISH))

@Composable
private fun RowScope.DurationPart(label: String, text: String, length: Int, update: (String) -> Unit) {
    OutlinedTextField(text, { if (it.length <= length && it.all(Char::isDigit)) update(it) },
        Modifier.weight(1f), label = { Text(label) }, placeholder = { Text("0") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RelativeDateDialog(close: () -> Unit, apply: (ZonedDateTime) -> Unit) {
    val zone = ZoneId.systemDefault()
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    var base by rememberSaveable { mutableStateOf(LocalDateTime.now(zone).withSecond(0).withNano(0).toString()) }
    val start = LocalDateTime.parse(base)
    var days by rememberSaveable { mutableStateOf("") }
    var hours by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf("") }
    var include by rememberSaveable { mutableStateOf(false) }
    var dateOpen by rememberSaveable { mutableStateOf(false) }
    val n = days.toIntOrNull() ?: 0
    val result = relativeDate(start, n, hours.toIntOrNull() ?: 0, minutes.toIntOrNull() ?: 0, include && n > 0, zone)
    var stale by remember { mutableStateOf(false) }
    LaunchedEffect(result) { stale = false }
    if (dateOpen) {
        val date = rememberDatePickerState(initialSelectedDateMillis = start.toLocalDate().toEpochDay() * DAY_MS)
        DatePickerDialog(onDismissRequest = { dateOpen = false }, confirmButton = {
            TextButton(enabled = date.selectedDateMillis != null, onClick = {
                date.selectedDateMillis?.let { base = LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS)).atTime(start.toLocalTime()).toString() }
                dateOpen = false
            }) { Text("Select") }
        }, dismissButton = { TextButton(onClick = { dateOpen = false }) { Text("Back") } }) { DatePicker(date) }
        return
    }
    val future = result != null && result.isAfter(ZonedDateTime.now(zone)) && !stale
    AlertDialog(onDismissRequest = close, title = { Text("Calculate task date") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Count from", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { base = LocalDateTime.now(zone).withSecond(0).withNano(0).toString() }) { Text("Use now") }
            }
            PreferenceLink("Start date", start.toLocalDate().format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.ENGLISH))) { dateOpen = true }
            TaskTimeField(start.hour, start.minute, { h, m -> base = start.withHour(h).withMinute(m).toString() }, "Start time")
            OutlinedTextField(days, { if (it.length <= 5 && it.all(Char::isDigit)) days = it },
                label = { Text("Calendar days") }, placeholder = { Text("0") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            if (n > 0) PreferenceSwitch("Count start date as day 1", include,
                if (include) "Day 1 is the selected date." else "Day 1 is the following date.") { include = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DurationPart("Hours", hours, 5) { hours = it }
                DurationPart("Minutes", minutes, 2) { minutes = it }
            }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Task date & time", style = MaterialTheme.typography.labelLarge)
                    Text(when {
                        (minutes.toIntOrNull() ?: 0) > 59 -> "Use 0–59 minutes."
                        n == 0 && (hours.toIntOrNull() ?: 0) == 0 && (minutes.toIntOrNull() ?: 0) == 0 -> "Enter a duration."
                        result == null -> "Choose a valid local time and a date through 2100."
                        !future -> "That time has passed. Choose a later time."
                        else -> result.taskStamp(use24)
                    })
                }
            }
            Text("Only the resulting date and time are saved. The reminder setting stays unchanged.",
                style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        TextButton(enabled = future, onClick = {
            if (result != null && result.isAfter(ZonedDateTime.now(zone))) apply(result) else stale = true
        }) { Text("Use date & time") }
    }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

