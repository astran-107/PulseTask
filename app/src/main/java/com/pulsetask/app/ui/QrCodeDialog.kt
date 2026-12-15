// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.pulsetask.app.R
import com.pulsetask.app.data.AttachmentStorage
import com.pulsetask.app.data.ChecklistItem
import com.pulsetask.app.data.DraftItem
import com.pulsetask.app.data.QrCodes
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val QrBackground = Color(0xFF101C30)
private val QrInk = Color(0xFF1B1F23)

/** Ce que montre la carte : contenu du QR code et photo de la tâche (dessinée dessous). */
class QrContent(val payload: String, val photo: Bitmap?)

/** Contenu de la carte de [task] : la forme de la photo voyage dans le QR code, pour que le
 *  receveur la retrouve sous le code. */
fun buildQrContent(context: Context, task: Task, items: List<ChecklistItem>, appVersion: String): QrContent {
    val photo = task.attachmentFileName?.let { AttachmentStorage.decodeSampledBitmap(context, it, 1200, 1200) }
    val payload = TaskTransfer.encode(
        task, items.map { DraftItem(it.label, it.isChecked) }, appVersion,
        photoAspect = photo?.let { it.width.toFloat() / it.height }
    )
    return QrContent(payload, photo)
}

/**
 * Carte de transfert d'une tâche, à faire scanner par un autre PulseTask : le QR code et la photo
 * de la tâche dessous, sur la même image (une seule prise de vue). Luminosité au maximum tant que
 * la fenêtre est ouverte, rétablie à la fermeture.
 */
@Composable
fun QrCodeDialog(title: String, content: QrContent, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // La fenêtre du dialogue demande la luminosité maximale ; elle disparaît avec lui.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = 1f } }
            onDispose { }
        }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val preview by produceState<Result<Bitmap>?>(initialValue = null, content) {
            value = withContext(Dispatchers.Default) {
                runCatching { checkNotNull(QrCodes.card(content.payload, content.photo, null, 1000)) }
            }
        }
        val card = preview?.getOrNull()

        Box(Modifier.fillMaxSize().background(QrBackground)) {
            Box(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 56.dp), contentAlignment = Alignment.Center) {
                Surface(color = Color.White, shape = MaterialTheme.shapes.extraLarge) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = QrInk,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        if (card != null) {
                            Image(
                                bitmap = card.asImageBitmap(), contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                            )
                        } else if (preview == null) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                        Text(stringResource(if (preview?.isFailure == true) R.string.qr_preview_failed
                            else R.string.qr_scan_hint), style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF5A6470), textAlign = TextAlign.Center)
                        FilledTonalButton(
                            onClick = { scope.launch { shareQrImage(context, content, title) } },
                            enabled = card != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.qr_send))
                        }
                    }
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = Color.White)
            }
        }
    }
}

/** Envoie la carte (titre en haut, QR code, photo) par messagerie : l'autre PulseTask la lit avec
 *  « Scanner un QR code », depuis sa galerie, ou en la partageant vers PulseTask. */
private suspend fun shareQrImage(context: Context, content: QrContent, title: String) {
    val file = withContext(Dispatchers.IO) {
        QrCodes.shareImage(context, content.payload, title, content.photo)
    } ?: return
    val uri = AttachmentStorage.uriFor(context, file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.qr_share_message, title))
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_sheet_title, title)))
}
