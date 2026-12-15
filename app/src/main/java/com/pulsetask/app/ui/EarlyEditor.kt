// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.ui

import androidx.compose.foundation.horizontalScroll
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
import com.pulsetask.app.data.*
import com.pulsetask.app.notification.ReminderPlan
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class EarlyWindow(val due: ZonedDateTime?, val gap: Int?, val next: ZonedDateTime? = null, val hasSchedule: Boolean = true) {
    fun upcoming(offset: EarlyOffset): ZonedDateTime? {
        val at = due?.let(offset::before) ?: return null
        val now = ZonedDateTime.now()
        if (at.isAfter(now) && (gap == null || at.isAfter(due.minusDays(gap.toLong())))) return at
        val following = next ?: return null
        return offset.before(following).takeIf { it.isAfter(now) && it.isAfter(due) }
    }

    fun conflict(items: List<EarlyOffset>): String? = earlyConflict(gap, due, items)
}

internal fun previewWindow(task: Task): EarlyWindow {
    val zone = ZoneId.systemDefault()
    val plan = task.copy(isDisabled = false, notifyAdvance = "J0",
        options = task.options.copy(delivery = Delivery.NOTIFICATION))
    fun nextAfter(now: Long) = ReminderPlan.remindersFor(plan, 11, "J0", now)
        .firstOrNull()?.let { Instant.ofEpochMilli(it.atMillis).atZone(zone) }
    val first = nextAfter(System.currentTimeMillis())
    val following = if (first != null && task.recurrenceStartDay != null)
        nextAfter(first.toInstant().toEpochMilli()) else null
    return EarlyWindow(first, task.minimumGap(), following)
}

internal fun ZonedDateTime.earlyText(use24: Boolean): String =
    format(DateTimeFormatter.ofPattern(if (use24) "MMM d, yyyy · HH:mm" else "MMM d, yyyy · h:mm a", Locale.ENGLISH))

@Composable
private fun RowScope.Part(name: String, text: String, digits: Int, update: (String) -> Unit) {
    OutlinedTextField(text, { if (it.length <= digits && it.all(Char::isDigit)) update(it) },
        modifier = Modifier.weight(1f), label = { Text(name) }, placeholder = { Text("0") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OffsetDialog(old: EarlyOffset?, others: List<EarlyOffset>, window: EarlyWindow,
    close: () -> Unit, save: (EarlyOffset) -> Unit) {
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val due = window.due
    fun value(n: Number?) = n?.takeIf { it.toLong() > 0 }?.toString().orEmpty()
    var months by rememberSaveable { mutableStateOf(value(old?.months)) }
    var days by rememberSaveable { mutableStateOf(value(old?.days)) }
    var hours by rememberSaveable { mutableStateOf(value(old?.minutes?.div(60))) }
    var mins by rememberSaveable { mutableStateOf(value(old?.minutes?.rem(60))) }
    var mode by rememberSaveable { mutableStateOf(if (old == null) Delivery.NOTIFICATION else old.delivery) }
    var stage by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickerError by rememberSaveable { mutableStateOf<String?>(null) }
    val m = months.toIntOrNull() ?: 0
    val d = days.toIntOrNull() ?: 0
    val h = hours.toLongOrNull() ?: 0
    val min = mins.toLongOrNull() ?: 0
    val candidate = EarlyOffset(m, d, h * 60 + min, mode)
    val at = window.upcoming(candidate)
    val error = when {
        m > 120000 || d > 7000000 || candidate.minutes > 60000000 -> "That duration is too long."
        m + d + h + min == 0L -> "Enter how early you want the reminder."
        due == null && window.hasSchedule -> "Choose a future task date and time first."
        !candidate.fits(window.gap) -> earlyConflict(window.gap, due, listOf(candidate))
        due != null && at == null -> "That time has passed. Choose a shorter lead time."
        others.any { it.months == m && it.days == d && it.minutes == candidate.minutes ||
            (at != null && window.upcoming(it) == at) } -> "A reminder already exists at this time."
        else -> null
    }
    if (stage == "date" && due != null) {
        val today = LocalDate.now().toEpochDay()
        val earliest = maxOf(today, due.toLocalDate().toEpochDay() - (window.gap ?: Int.MAX_VALUE))
        val latest = due.toLocalDate().toEpochDay()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = ((picked ?: at?.toLocalDate()?.toEpochDay() ?: latest).coerceIn(earliest, latest)) * DAY_MS,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    Math.floorDiv(utcTimeMillis, DAY_MS) in earliest..latest
            })
        DatePickerDialog(onDismissRequest = { stage = "" }, confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                picked = state.selectedDateMillis?.let { Math.floorDiv(it, DAY_MS) }
                pickerError = null
                stage = "clock"
            }) { Text("Next") }
        }, dismissButton = { TextButton(onClick = { stage = "" }) { Text("Back") } }) {
            DatePicker(state)
        }
        return
    }
    if (stage == "clock" && due != null) {
        val initial = at ?: due
        val clock = rememberTimePickerState(initial.hour, initial.minute, use24)
        AlertDialog(onDismissRequest = { stage = "date" }, title = { Text("Reminder time") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(LocalDate.ofEpochDay(picked!!).toString())
                    Box(Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp)) { TimeInput(clock) }
                    pickerError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }, confirmButton = {
                TextButton(onClick = {
                    val local = LocalDate.ofEpochDay(picked!!).atTime(clock.hour, clock.minute)
                    val chosen = local.atZone(due.zone)
                    when {
                        chosen.toLocalDateTime() != local -> pickerError = "This local time does not exist."
                        !chosen.isBefore(due) -> pickerError = "Choose a time before the task."
                        !chosen.isAfter(ZonedDateTime.now()) -> pickerError = "Choose a future time."
                        else -> {
                            val pickedOffset = pickedOffset(due, chosen, mode) ?: return@TextButton
                            months = ""
                            days = value(pickedOffset.days)
                            hours = value(pickedOffset.minutes / 60)
                            mins = value(pickedOffset.minutes % 60)
                            stage = ""
                        }
                    }
                }) { Text("Use time") }
            }, dismissButton = { TextButton(onClick = { stage = "date" }) { Text("Back") } })
        return
    }
    AlertDialog(onDismissRequest = close, title = { Text("Early reminder") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (due != null) {
                Text("Task · " + due.earlyText(use24), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { stage = "date" }, modifier = Modifier.fillMaxWidth()) { Text("Pick date & time") }
            }
            Text("Time before task", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Part("Months", months, 6) { months = it }
                Part("Days", days, 7) { days = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Part("Hours", hours, 7) { hours = it }
                Part("Minutes", mins, 8) { mins = it }
            }
            if (error != null) Text(error, color = if (candidate.label.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.error)
            else Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(candidate.label + " before", style = MaterialTheme.typography.titleSmall)
                    if (at != null) {
                        Text(at.earlyText(use24))
                        if (due != null && at.isAfter(due)) Text("Applies to the following occurrence.")
                    }
                }
            }
            Text("Deliver as", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Delivery.NOTIFICATION, Delivery.SILENT, Delivery.ALARM, null).forEach { delivery ->
                    FilterChip(mode == delivery, { mode = delivery }, label = {
                        Text(when (delivery) {
                            Delivery.SILENT -> "Silent"
                            null -> "Same as task"
                            else -> delivery.label
                        })
                    })
                }
            }
        }
    }, confirmButton = {
        TextButton(enabled = error == null, onClick = { save(candidate) }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

