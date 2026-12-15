// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pulsetask.app.R

@Composable
internal fun IntervalDialog(
    title: String, initial: Int, presets: List<Pair<String, Int>>, hint: String,
    dismiss: () -> Unit, action: String? = null, save: (Int) -> Unit
) {
    var custom by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf(initial.takeIf { it > 0 }?.toString().orEmpty()) }
    val amount = input.toIntOrNull()?.takeIf { it > 0 }
    fun back() { if (custom) custom = false else dismiss() }
    AlertDialog(onDismissRequest = ::back, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (custom) {
                OutlinedTextField(input, { if (it.length <= 10 && it.all(Char::isDigit)) input = it },
                    label = { Text("Days") }, singleLine = true,
                    isError = input.isNotEmpty() && amount == null,
                    supportingText = {
                        Text(if (amount == null) "Enter a whole number of days above zero."
                        else if (action == "Purge") "Delete permanently after $amount " + (if (amount == 1) "day" else "days") + " in Trash"
                        else if (action != null)
                            "$action $amount " + (if (amount == 1) "day" else "days") + " after completion"
                        else if (amount == 1) "Every day" else "Every $amount days")
                    }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            } else {
                presets.forEach { (label, value) ->
                    FilledTonalButton(onClick = { save(value) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
                OutlinedButton(onClick = { custom = true }, modifier = Modifier.fillMaxWidth()) { Text("Custom") }
            }
            Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        if (custom) TextButton(enabled = amount != null, onClick = { amount?.let(save) }) { Text("Save") }
        else TextButton(onClick = dismiss) { Text("Cancel") }
    }, dismissButton = {
        if (custom) TextButton(onClick = ::back) { Text("Back") }
    })
}

@Composable
internal fun DurationDialog(initial: Int, fallback: Int, dismiss: () -> Unit, save: (Int?) -> Unit) {
    var input by rememberSaveable { mutableStateOf(initial.toString()) }
    val value = input.toIntOrNull()?.takeIf { it in 1..20 }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Alarm duration") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(input, { if (it.length <= 2 && it.all(Char::isDigit)) input = it },
                label = { Text("Minutes") }, singleLine = true, isError = value == null,
                supportingText = { Text("Choose 1 to 20 minutes") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            TextButton(onClick = { save(null) }) { Text("Reset to $fallback min") }
        }
    }, confirmButton = {
        TextButton(onClick = { value?.let(save) }, enabled = value != null) { Text("Save") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable
internal fun TaskNote(field: TextFieldValue, update: (TextFieldValue) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
    val label = stringResource(R.string.form_note_label)
    OutlinedTextField(field, update, Modifier.fillMaxWidth(), label = { Text(label) },
        minLines = 2, maxLines = 4, keyboardOptions = keyboard, trailingIcon = {
            IconButton(onClick = { expanded = true }) { Icon(Icons.Outlined.Fullscreen, "Expand note") }
        })
    if (expanded) Dialog(onDismissRequest = { expanded = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = { expanded = false }) {
                        Icon(Icons.Outlined.FullscreenExit, "Collapse note")
                    }
                }
                OutlinedTextField(field, update, Modifier.fillMaxWidth().weight(1f), keyboardOptions = keyboard)
                TextButton(onClick = { expanded = false }) { Text("Done") }
            }
        }
    }
}

@Composable
internal fun NotePreview(id: Int, title: String, note: String) {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Outlined.Description, stringResource(R.string.cd_note),
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
    if (open) AlertDialog(onDismissRequest = { open = false },
        title = { Text(title, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(note, Modifier.verticalScroll(rememberScrollState()))
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } })
}
