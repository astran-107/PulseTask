// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pulsetask.app.R
import com.pulsetask.app.data.AttachmentStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Photo jointe à une tâche : miniature affichée directement (`maxHeight`), agrandie en
 *  plein écran au tap — sinon impossible de vraiment voir le produit à acheter. Partagé
 *  entre `TaskFormScreen` et `TaskActionScreen`. */
@Composable
fun AttachmentPhoto(fileName: String, modifier: Modifier = Modifier, maxHeight: Dp = 240.dp) {
    val context = LocalContext.current
    var bitmap     by remember(fileName) { mutableStateOf<Bitmap?>(null) }
    var fullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(fileName) {
        bitmap = withContext(Dispatchers.IO) {
            AttachmentStorage.decodeSampledBitmap(context, fileName, 1024, 1024)
        }
    }

    val bmp = bitmap ?: return
    // L'image prend exactement les proportions de la photo (aspectRatio), centrée : les coins
    // arrondis s'appliquent à la photo elle-même. Avant, l'image occupait toute la largeur et la
    // photo (plus étroite, ContentScale.Fit) gardait des coins carrés ; seule la photo est cliquable.
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = stringResource(R.string.form_attachment_label),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .heightIn(max = maxHeight)
                .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                .clip(RoundedCornerShape(12.dp))
                .clickable { fullscreen = true }
        )
    }

    if (fullscreen) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { fullscreen = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.form_attachment_label),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
