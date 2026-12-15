// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R
import com.pulsetask.app.data.AttachmentStorage
import com.pulsetask.app.data.ChecklistItem
import com.pulsetask.app.data.DraftItem
import com.pulsetask.app.data.SharedText
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.effectiveDueAt
import com.pulsetask.app.data.recurrenceLabel

/** Panneau « Partager « titre » » de la page d'actions (panneau du bas, plus grand qu'un menu). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareTaskSheet(title: String, onDismiss: () -> Unit, onSend: () -> Unit, onShowQr: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Text(
            stringResource(R.string.share_sheet_title, title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
        )
        ShareSheetRow(Icons.AutoMirrored.Filled.Send, R.string.share_send, R.string.share_send_hint, onSend)
        ShareSheetRow(Icons.Filled.QrCode2, R.string.share_qr, R.string.share_qr_hint, onShowQr)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun ShareSheetRow(icon: ImageVector, label: Int, hint: Int?, onClick: () -> Unit) {
    ListItem(
        headlineContent   = { Text(stringResource(label)) },
        supportingContent = hint?.let { { Text(stringResource(it)) } },
        leadingContent    = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        colors   = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp)
    )
}

/** Envoie [task] en texte lisible par tous (cf. [SharedText]), avec sa photo s'il y en a une. */
fun shareTaskAsText(context: Context, task: Task, items: List<ChecklistItem>) {
    val text = SharedText.format(
        task.title, task.note, items.map { DraftItem(it.label, it.isChecked) }, shareInfoLine(context, task)
    )
    val photo = task.attachmentFileName?.let { sharedPhotoUri(context, it) }
    val send = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_SUBJECT, task.title)   // objet d'un mail
        putExtra(Intent.EXTRA_TEXT, text)
        if (photo != null) {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, photo)
            clipData = ClipData.newRawUri(null, photo)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            type = "text/plain"
        }
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_sheet_title, task.title)))
}

/** Ligne d'info lisible : récurrence et prochaine échéance, ou date d'une tâche ponctuelle.
 *  Écrite dans la langue de l'expéditeur, donc ignorée à la relecture (cf. [SharedText.parse]). */
private fun shareInfoLine(context: Context, task: Task): String? {
    val locale = java.util.Locale.ENGLISH
    val due = formatShortDay(task.effectiveDueAt, locale)
    return if (task.recurrenceType == "ONE_SHOT") {
        if (task.targetDate > 0L) "${SharedText.DATE_MARK} $due" else null
    } else {
        task.recurrenceLabel(context)?.let {
            "${SharedText.RECURRENCE_MARK} $it · ${context.getString(R.string.share_next_due, due)}"
        }
    }
}

// URI that the receiving app can read.
private fun sharedPhotoUri(context: Context, fileName: String): Uri? {
    val file = AttachmentStorage.fileFor(context, fileName).takeIf { it.exists() } ?: return null
    return AttachmentStorage.uriFor(context, file)
}
