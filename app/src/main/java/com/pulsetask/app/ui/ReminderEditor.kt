// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pulsetask.app.data.*
import androidx.compose.foundation.horizontalScroll
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import com.pulsetask.app.notification.AlarmSettings
import com.pulsetask.app.notification.NotificationPreference
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun timeLabel(hour: Int, minute: Int, use24: Boolean): String =
    LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a", Locale.ENGLISH))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderEditor(
    hour: Int, advance: String, options: TaskOptions,
    onTime: (Int, Int) -> Unit, onAdvance: (String) -> Unit, onOptions: (TaskOptions) -> Unit, showTime: Boolean = true,
    window: EarlyWindow = EarlyWindow(null, null, hasSchedule = false)
) {
    val context = LocalContext.current
    val offsets = remember(advance) { EarlyOffset.parse(advance) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var index by rememberSaveable { mutableIntStateOf(-1) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun close() { dialog = "" }
    fun set(items: List<EarlyOffset>) = onAdvance(EarlyOffset.encode(items))

    if (showTime) TaskTimeField(hour, options.dueMinute, onTime)
    PreferenceLink("Reminder", options.delivery.label, Icons.Outlined.Notifications) { dialog = "delivery" }
    if (options.delivery == Delivery.FULL_SCREEN && !AlarmSettings.canShowFullScreen(context)) {
        Text("Full-screen access is off. Android may show an alarm notification instead.")
    }
    if (options.delivery == Delivery.NOTIFICATION) {
        Text("Android controls notification sounds. Choose an alarm for a custom tone.",
            style = MaterialTheme.typography.bodySmall)
    }
    if (options.delivery != Delivery.NONE) {
        if (offsets.isEmpty()) PreferenceLink("Early reminders",
            if (window.hasSchedule && window.due == null) "Set a future task date and time first" else "None",
            enabled = !window.hasSchedule || window.due != null) {
            index = -1
            dialog = "offset"
        }
        val use24 = android.text.format.DateFormat.is24HourFormat(context)
        window.conflict(offsets)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        offsets.withIndex().sortedBy { window.upcoming(it.value)?.toInstant() }.forEach { (i, offset) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { index = i; dialog = "offset" }, modifier = Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(offset.label + " before", style = MaterialTheme.typography.titleSmall)
                        Text((offset.delivery ?: options.delivery).label, style = MaterialTheme.typography.labelMedium)
                        window.upcoming(offset)?.let { Text(it.earlyText(use24), style = MaterialTheme.typography.bodySmall) }
                            ?: Text("No upcoming alert for this occurrence", style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = { set(offsets - offset) }) {
                    Icon(Icons.Outlined.Close, "Remove " + offset.label)
                }
            }
        }
        if (offsets.isNotEmpty()) TextButton(onClick = { index = -1; dialog = "offset" }) {
            Text("+ Add early reminder")
        }
    }
    if (options.delivery.rings) {
        val minutes = options.alarmMinutes ?: AlarmSettings.read(context).minutes
        val snooze = options.snoozeMinutes ?: AlarmSettings.snoozeMinutes(context)
        PreferenceLink(if (expanded) "Hide alarm options" else "Alarm options",
            "$minutes min · Snooze " + AlarmSettings.snoozeDurationLabel(context, snooze),
            Icons.Outlined.Alarm) { expanded = !expanded }
        if (expanded) AlarmOverrides(options, onOptions)
    }
    when (dialog) {
        "delivery" -> Choices("Reminder", Delivery.entries.map { it.label }, options.delivery.ordinal, ::close) {
            onOptions(options.copy(delivery = Delivery.entries[it]))
            close()
        }
        "offset" -> OffsetDialog(offsets.getOrNull(index), offsets.filterIndexed { i, _ -> i != index }, window, ::close) { value ->
            val edited = offsets.toMutableList()
            if (index in edited.indices) edited[index] = value else edited.add(value)
            set(edited)
            close()
        }
    }
}

@Composable
private fun Choices(title: String, labels: List<String>, selected: Int, close: () -> Unit, choose: (Int) -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            labels.forEachIndexed { i, label ->
                TextButton(onClick = { choose(i) }, modifier = Modifier.fillMaxWidth()) {
                    RadioButton(i == selected, onClick = null)
                    Text(label, Modifier.weight(1f).padding(start = 12.dp))
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
private fun AlarmOverrides(options: TaskOptions, change: (TaskOptions) -> Unit) {
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf("") }
    fun close() { dialog = "" }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
                ?.takeIf { it.scheme == "content" }?.let { change(options.copy(taskSound = it.toString())) }
        }
    }
    val defaults = remember(context) { AlarmSettings.read(context) }
    val snooze = options.snoozeMinutes ?: AlarmSettings.snoozeMinutes(context)
    val duration = options.alarmMinutes ?: defaults.minutes
    val sound = options.taskSound ?: defaults.sound
    val tone = when (sound) {
        AlarmSettings.PILLSOS -> 0
        AlarmSettings.SYSTEM -> 1
        else -> 2
    }
    val sounds = listOf("PulseTask", "System alarm", "Choose a sound")
    PreferenceLink("Alarm sound", if (tone == 2) "Custom sound" else sounds[tone]) { dialog = "sound" }
    PreferenceSwitch("Vibration", options.taskVibrate ?: defaults.vibrate) {
        change(options.copy(taskVibrate = it))
    }
    PreferenceLink("Alarm duration", "$duration min") { dialog = "duration" }
    PreferenceLink("Snooze duration", AlarmSettings.snoozeDurationLabel(context, snooze)) { dialog = "snooze" }
    when (dialog) {
        "sound" -> Choices("Alarm sound", sounds, tone, ::close) {
            close()
            if (it == 2) {
                try {
                    picker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    })
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(context, "Sound picker unavailable", android.widget.Toast.LENGTH_SHORT).show()
                }
            } else change(options.copy(taskSound = if (it == 0) AlarmSettings.PILLSOS else AlarmSettings.SYSTEM))
        }
        "duration" -> DurationDialog(duration, defaults.minutes, ::close) {
            change(options.copy(alarmMinutes = it))
            close()
        }
        "snooze" -> AlarmSnoozeDialog(snooze, ::close) {
            change(options.copy(snoozeMinutes = it))
            close()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskTimeField(hour: Int, minute: Int, onTime: (Int, Int) -> Unit, title: String = "Task time") {
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    var open by rememberSaveable { mutableStateOf(false) }
    fun close() { open = false }
    PreferenceLink(title, timeLabel(hour, minute, use24), Icons.Outlined.Schedule) { open = true }
    if (open) {
        val state = rememberTimePickerState(hour, minute, use24)
        var dial by rememberSaveable { mutableStateOf(false) }
        androidx.compose.ui.window.Dialog(onDismissRequest = ::close,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.padding(8.dp).widthIn(max = 380.dp), shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        if (dial) TimePicker(state, layoutType = TimePickerLayoutType.Vertical)
                        else TimeInput(state)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { dial = !dial }) { Text(if (dial) "Keyboard" else "Clock") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = ::close) { Text("Cancel") }
                        TextButton(onClick = { onTime(state.hour, state.minute); close() }) { Text("Save") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickReminder(task: Task, dismiss: () -> Unit, skip: SkipChoice?, postpone: (Long) -> Unit, save: (Task) -> Unit) {
    val context = LocalContext.current
    val initialHour = task.notifyHour.takeIf { it in 0..23 } ?: NotificationPreference.getHour(context)
    val initialAdvance = task.notifyAdvance.ifEmpty { NotificationPreference.getAdvance(context) }
    var hour by rememberSaveable(task.id) { mutableIntStateOf(initialHour) }
    var advance by rememberSaveable(task.id) { mutableStateOf(initialAdvance) }
    var options by rememberSaveable(task.id) { mutableStateOf(task.options) }
    val window = remember(task, hour, options.dueMinute) {
        previewWindow(task.copy(notifyHour = hour, options = options))
    }
    val conflict = options.delivery != Delivery.NONE && window.conflict(EarlyOffset.parse(advance)) != null
    var moving by rememberSaveable(task.id) { mutableStateOf(false) }
    val changed = hour != initialHour || advance != initialAdvance || options != task.options
    ModalBottomSheet(onDismissRequest = { if (moving) moving = false else dismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
            if (moving) {
                PostponeControls(task, skip, postpone) { moving = false }
                return@Column
            }
            ReminderEditor(hour, advance, options, { h, m -> hour = h; options = options.copy(dueMinute = m) },
                { advance = it }, { options = it }, window = window)
            if (!changed && TaskRules.canSnooze(task)) PreferenceLink("Postpone task", "Move to a later date · Keep the same time") { moving = true }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = dismiss) { Text("Cancel") }
                Button(enabled = changed && !conflict, onClick = {
                    save(task.copy(
                        notifyHour = if (hour == initialHour) task.notifyHour else hour,
                        notifyAdvance = if (advance == initialAdvance) task.notifyAdvance else advance,
                        options = options
                    ))
                    dismiss()
                }) { Text("Save") }
            }
        }
    }
}
