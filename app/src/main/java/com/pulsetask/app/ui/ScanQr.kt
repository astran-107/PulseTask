// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pulsetask.app.R
import com.pulsetask.app.data.AttachmentStorage
import com.pulsetask.app.viewmodel.TaskViewModel
import java.io.File

/** Les deux façons de lire un QR code de tâche, prêtes à être lancées depuis le panneau. */
class QrScanner(val hasCamera: Boolean, val takePhoto: () -> Unit, val pickImage: () -> Unit)

/**
 * Lecture d'un QR code de tâche : photo prise avec l'appareil photo (fichier temporaire, supprimé
 * après lecture) ou image choisie (capture reçue par messagerie). À appeler au niveau de l'écran,
 * pas dans le panneau : il se ferme avant le retour de l'appareil photo, qui serait alors perdu.
 */
@Composable
fun rememberQrScanner(viewModel: TaskViewModel): QrScanner {
    val context = LocalContext.current
    // Chemin sauvegardé : l'activité peut être détruite pendant que l'appareil photo est ouvert.
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = cameraPath?.let(::File)
        cameraPath = null
        if (success && file != null && file.length() > 0L) viewModel.scanQrImage(Uri.fromFile(file), tempFile = file)
        else file?.delete()
    }
    val launchCamera: () -> Unit = {
        val file = File(context.cacheDir, "shared").apply { mkdirs() }.resolve("scan-${System.currentTimeMillis()}.jpg")
        cameraPath = file.path
        if (!camera.launchOrToast(context, AttachmentStorage.uriFor(context, file))) {
            cameraPath = null
            file.delete()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.scanQrImage(uri)
    }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    return QrScanner(
        hasCamera = hasCamera,
        takePhoto = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchCamera()
            } else {
                permission.launch(Manifest.permission.CAMERA)
            }
        },
        pickImage = {
            picker.launchOrToast(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    )
}

/** Panneau « Scanner un QR code » (panneau du bas, comme « Partager »). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanQrSheet(scanner: QrScanner, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Text(
            stringResource(R.string.menu_scan_qr),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        Text(
            stringResource(R.string.scan_sheet_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp)
        )
        if (scanner.hasCamera) {
            ShareSheetRow(Icons.Filled.PhotoCamera, R.string.scan_take_photo, null) { onDismiss(); scanner.takePhoto() }
        }
        ShareSheetRow(Icons.Filled.PhotoLibrary, R.string.scan_pick_image, null) { onDismiss(); scanner.pickImage() }
        Spacer(Modifier.height(24.dp))
    }
}
