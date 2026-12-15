// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulsetask.app.data.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulsetask.app.viewmodel.TaskViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArchiveScreen(vm: TaskViewModel, back: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf<Int?>(null) }
    val rows by vm.archive.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    var trash by rememberSaveable { mutableStateOf(false) }
    var retention by remember { mutableIntStateOf(TrashRetention.days(context)) }
    var editRetention by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<Int?>(null) }
    val trashCount = remember(rows) { rows.count { it.inTrash } }
    val query = search.trim()
    val shown by key(trash, query) {
        produceState(emptyList<ArchiveRow>(), rows) {
            value = withContext(Dispatchers.Default) { rows.filter { it.inTrash == trash && it.matches(query) } }
        }
    }
    if (editRetention) IntervalDialog("Auto-delete from Trash", retention, listOf("Never" to 0),
        "Applies to all items, counting from the day each was moved to Trash.",
        { editRetention = false }, action = "Purge") { days ->
        editRetention = false
        if (days > 0 && (retention == 0 || days < retention)) pending = days
        else {
            TrashRetention.set(context, days)
            retention = days
        }
    }
    pending?.let { days ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("Shorten recovery period?") },
            text = { Text("Items in Trash for at least $days ${if (days == 1) "day" else "days"} will be permanently deleted at the next cleanup.") },
            confirmButton = { TextButton(onClick = {
                TrashRetention.set(context, days)
                retention = days
                pending = null
            }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } })
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Archive & Trash") }, navigationIcon = {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        })
    }) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 16.dp).imePadding()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Archive", "Trash").forEachIndexed { index, name ->
                    val bin = index == 1
                    FilterChip(selected = trash == bin, onClick = { trash = bin; search = "" },
                        label = { Text("$name  ·  " + (if (bin) trashCount else rows.size - trashCount)) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                }
            }
            if (trash) PreferenceLink("Auto-delete from Trash", when (retention) {
                0 -> "Never"
                1 -> "After 1 day in Trash"
                else -> "After $retention days in Trash"
            }) { editRetention = true }
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                label = { Text("Search tasks, notes and checklists") }, singleLine = true)
            Spacer(Modifier.height(12.dp))
            LazyColumn {
                if (shown.isEmpty()) item { Text(if (query.isNotEmpty()) "No matches" else if (trash) "Trash is empty" else "Archive is empty") }
                items(shown, key = { it.id }) { row ->
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium)
                        val detail = row.labels.firstOrNull { query.isNotEmpty() && it.contains(query, true) } ?: row.note
                        if (detail.isNotBlank()) Text(detail, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatDate(row.archivedAt), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { vm.restoreArchived(row.id, row.inTrash) }) { Text("Restore") }
                            IconButton(onClick = { deleting = row.id }) {
                                if (trash) Icon(Icons.Outlined.DeleteForever, "Delete permanently", tint = MaterialTheme.colorScheme.error)
                                else Icon(Icons.Outlined.Delete, "Move to Trash")
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    rows.firstOrNull { it.id == deleting && it.inTrash == trash }?.let { row ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(if (row.inTrash) "Delete permanently?" else "Move to Trash?") },
            text = { Text(row.title, maxLines = 4, overflow = TextOverflow.Ellipsis) },
            confirmButton = { TextButton(onClick = { deleting = null; if (row.inTrash) vm.deleteArchived(row.id) else vm.trashArchived(row.id) }) {
                Text(if (row.inTrash) "Delete permanently" else "Move to Trash", color = MaterialTheme.colorScheme.error)
            } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@Composable
internal fun CompletionEditor(days: Int, trash: Boolean, change: (Int, Boolean) -> Unit) {
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = if (days < 0) "Keep" else if (trash) "Move to Trash" else "Archive"
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("After completion", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Keep", "Archive", "Move to Trash").forEach { label ->
                    FilterChip(selected = selected == label, onClick = {
                        if (label == "Keep") change(-1, false) else dialog = label
                    }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            val action = if (trash) "Move to Trash" else "Archive"
            Text(when {
                days < 0 -> "Keep on the main list indefinitely"
                days == 0 -> "$action immediately"
                days == 1 -> "$action after 1 day"
                else -> "$action after $days days"
            }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    dialog?.let { label ->
        val deleting = label == "Move to Trash"
        val action = if (deleting) "Move to Trash" else "Archive"
        IntervalDialog(action, days, listOf("Immediately" to 0),
            if (deleting) "Recoverable until Trash is emptied." else "Archived tasks stay until you move or restore them.",
            { dialog = null }, action = action) {
            change(it, deleting)
            dialog = null
        }
    }
}
