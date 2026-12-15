// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.data.effectiveDueAt
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Option « Passer cette fois » du dialogue de report (tâches récurrentes) : [label] (« Passer
 *  cette semaine »…), [next] (date de l'occurrence suivante, déjà formatée) et l'action. */
class SkipChoice(val label: String, val next: String, val onSkip: () -> Unit)

/** Jour court lisible : « lun. 19 oct. » / « Mon 19 Oct », avec l'année si ce n'est pas l'année
 *  en cours (« dim. 26 sept. 2027 » : sans elle, une tâche tous les 180 jours semblait due le
 *  mois dernier). [bestPattern] adapte le motif à la langue (« Mo., 19. Okt. » en allemand) ;
 *  les tests JUnit le remplacent, la fonction d'Android n'existant pas hors d'un appareil. */
fun formatShortDay(
    millis: Long,
    locale: Locale,
    nowMillis: Long = System.currentTimeMillis(),
    bestPattern: (Locale, String) -> String = { l, skeleton ->
        android.text.format.DateFormat.getBestDateTimePattern(l, skeleton)
    }
): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = millis
    val year = cal.get(Calendar.YEAR)
    cal.timeInMillis = nowMillis
    val currentYear = cal.get(Calendar.YEAR)
    val skeleton = if (year == currentYear) "EEE d MMM" else "EEE d MMM yyyy"
    val pattern = bestPattern(locale, skeleton)
    return SimpleDateFormat(pattern, locale).format(Date(millis))
}

/** Option « Passer » pour [task], ou `null` si passer n'a pas de sens (ponctuelle, en pause…). */
@Composable
fun rememberSkipChoice(task: Task, onSkip: () -> Unit): SkipChoice? {
    val locale = java.util.Locale.ENGLISH
    val skipped = remember(task) { TaskRules.skipOccurrence(task, System.currentTimeMillis()) } ?: return null
    val label = stringResource(
        when (TaskRules.skipKind(task)) {
            TaskRules.SkipKind.WEEK  -> R.string.skip_this_week
            TaskRules.SkipKind.MONTH -> R.string.skip_this_month
            TaskRules.SkipKind.ONCE  -> R.string.skip_this_time
        }
    )
    val next = stringResource(R.string.skip_next, formatShortDay(skipped.effectiveDueAt, locale))
    return SkipChoice(label, next, onSkip)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnoozeSheet(
    task: Task,
    skip: SkipChoice? = null,
    onSnoozeUntil: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
            PostponeControls(task, skip, onSnoozeUntil, onDismiss)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostponeControls(task: Task, skip: SkipChoice?, apply: (Long) -> Unit, back: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val zone = java.time.ZoneId.systemDefault()
    val use24 = android.text.format.DateFormat.is24HourFormat(context)
    val hour = task.notifyHour.takeIf { it in 0..23 }
        ?: com.pulsetask.app.notification.NotificationPreference.getHour(context)
    val now = System.currentTimeMillis()
    val minDay = DateLogic.localDate(TaskRules.minSnoozeDate(task, now))
    val base = minDay.minusDays(1)
    val due = DateLogic.localDate(task.effectiveDueAt)
    var days by rememberSaveable(task.id) { mutableStateOf("1") }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val count = days.toIntOrNull()?.takeIf { it in 1..99999 }
    val day = count?.let { base.plusDays(it.toLong()) }?.takeIf { it.year <= 2100 }
    val local = day?.atTime(hour, task.options.dueMinute)
    val target = local?.atZone(zone)?.takeIf { it.toLocalDateTime() == local }
    val formatter = java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.ENGLISH)
    if (calendar) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (day ?: minDay).toEpochDay() * 86400000L,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    Math.floorDiv(utcTimeMillis, 86400000L) >= minDay.toEpochDay()
            })
        DatePickerDialog(onDismissRequest = { calendar = false }, confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { days = (Math.floorDiv(it, 86400000L) - base.toEpochDay()).toString() }
                calendar = false
            }) { Text("Select") }
        }, dismissButton = { TextButton(onClick = { calendar = false }) { Text("Back") } }) {
            DatePicker(state)
        }
    }
    Text("Postpone task", style = MaterialTheme.typography.titleMedium)
    Text("Scheduled for " + due.format(formatter) + " · " + timeLabel(hour, task.options.dueMinute, use24),
        style = MaterialTheme.typography.bodyMedium)
    Text(if (base > due) "Overdue. Count from today and keep the task time."
        else "Count from the scheduled date and keep the task time.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(days, { if (it.length <= 5 && it.all(Char::isDigit)) days = it },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Days to postpone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 3, 7).forEach { n ->
            OutlinedButton(onClick = { days = n.toString() }, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)) { Text(if (n == 1) "1 day" else "$n days") }
        }
    }
    PreferenceLink("Pick a date", target?.taskStamp(use24) ?: "Select a valid future day", Icons.Filled.CalendarMonth,
        enabled = minDay.year <= 2100) { calendar = true }
    if (task.alarmSnoozedUntil > now) Text("This replaces the pending alarm snooze.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = back) { Text("Back") }
        androidx.compose.material3.Button(enabled = target != null, onClick = {
            target?.let { apply(it.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()) }
        }) { Text("Postpone") }
    }
    if (skip != null) {
        HorizontalDivider()
        PreferenceLink(skip.label, skip.next, Icons.Filled.SkipNext, onClick = skip.onSkip)
    }
}
