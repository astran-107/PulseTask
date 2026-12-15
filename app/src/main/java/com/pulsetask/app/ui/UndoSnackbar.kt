// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R
import com.pulsetask.app.viewmodel.DeleteUndoItem
import com.pulsetask.app.viewmodel.SkipUndoItem
import com.pulsetask.app.viewmodel.UndoItem
import kotlinx.coroutines.delay

// ── Undo snackbar stack ──────────────────────────────────────────────────────

@Composable
internal fun UndoSnackbarStack(
    items: List<UndoItem>,
    onUndo: (UndoItem) -> Unit,
    onExpire: (UndoItem) -> Unit,
    deleteItems: List<DeleteUndoItem>,
    onUndoDelete: (DeleteUndoItem) -> Unit,
    onExpireDelete: (DeleteUndoItem) -> Unit,
    skipItems: List<SkipUndoItem>,
    onUndoSkip: (SkipUndoItem) -> Unit,
    onExpireSkip: (SkipUndoItem) -> Unit,
    infoMessage: String?,
    modifier: Modifier = Modifier
) {
    val locale = java.util.Locale.ENGLISH
    Column(
        modifier = modifier.animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            key("done-${item.addedAt}") {
                LaunchedEffect(item.addedAt) {
                    delay(6_000)
                    onExpire(item)
                }
                UndoSnackbarItem(
                    label  = stringResource(R.string.undo_done_label, item.task.title),
                    onUndo = { onUndo(item) }
                )
            }
        }
        skipItems.forEach { item ->
            key("skipped-${item.addedAt}") {
                LaunchedEffect(item.addedAt) {
                    delay(6_000)
                    onExpireSkip(item)
                }
                UndoSnackbarItem(
                    label  = stringResource(if (item.snoozed) R.string.undo_snoozed_label else R.string.undo_skipped_label,
                        item.before.title, formatShortDay(item.nextDue, locale)),
                    onUndo = { onUndoSkip(item) }
                )
            }
        }
        // Message d'information sans bouton (« Tâche ajoutée · date »), même présentation.
        if (infoMessage != null) {
            key("info-$infoMessage") { UndoSnackbarItem(label = infoMessage, onUndo = null) }
        }
        deleteItems.forEach { item ->
            key("deleted-${item.addedAt}") {
                LaunchedEffect(item.addedAt) {
                    delay(6_000)
                    onExpireDelete(item)
                }
                UndoSnackbarItem(
                    label  = stringResource(R.string.undo_deleted_label, item.task.title),
                    onUndo = { onUndoDelete(item) }
                )
            }
        }
    }
}

@Composable
private fun UndoSnackbarItem(label: String, onUndo: (() -> Unit)?) {
    val bgColor = MaterialTheme.colorScheme.inverseSurface
    var textOverflows by remember { mutableStateOf(false) }

    Surface(
        shape           = MaterialTheme.shapes.small,
        color           = bgColor,
        shadowElevation = 6.dp,
        modifier        = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Row(
            modifier          = Modifier.padding(start = 16.dp, end = if (onUndo != null) 4.dp else 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Text(
                    text     = label,
                    color    = MaterialTheme.colorScheme.inverseOnSurface,
                    style    = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.fillMaxWidth(),
                    onTextLayout = { result -> textOverflows = result.hasVisualOverflow }
                )
                if (textOverflows) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(48.dp)
                            .background(Brush.horizontalGradient(listOf(Color.Transparent, bgColor)))
                    )
                }
            }
            if (onUndo != null) {
                TextButton(onClick = onUndo) {
                    Text(stringResource(R.string.undo_label),
                        color = MaterialTheme.colorScheme.inversePrimary,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
