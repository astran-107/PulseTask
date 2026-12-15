// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsetask.app.R
import com.pulsetask.app.ui.theme.PulseTaskLayout
import com.pulsetask.app.data.QrCodes
import com.pulsetask.app.data.Task
import android.widget.Toast
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.data.recurrenceLabel
import com.pulsetask.app.data.statusLabel
import com.pulsetask.app.viewmodel.TaskViewModel
import com.pulsetask.app.data.AppPreference
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.foundation.shape.RoundedCornerShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskActionScreen(
    viewModel: TaskViewModel = viewModel(),
    taskId: Int,
    onBack: () -> Unit = {},
    // Retour automatique si la tâche n'existe plus (sans le garde « écran actif » de onBack).
    onTaskMissing: () -> Unit = onBack,
    onEdit: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    // Astuce « toucher l'icône pour modifier » : lue une fois à l'ouverture de l'écran
    val showEditTip = remember { AppPreference.showEditShortcutTip(context) }
    // Décorations de fin d'année (guirlande, sol enneigé et maison).
    var task       by remember { mutableStateOf<Task?>(null) }
    var loading    by remember { mutableStateOf(true) }
    var showSnooze by rememberSaveable { mutableStateOf(false) }
    // Checklist « live » : cocher/ajouter se reflète tout de suite (écrit en base à chaque geste)
    val checklistItems by remember(taskId) { viewModel.checklistFlow(taskId) }
        .collectAsState(initial = emptyList())
    var newItemText by rememberSaveable { mutableStateOf("") }
    var addingItem  by rememberSaveable { mutableStateOf(false) }
    var showShare   by rememberSaveable { mutableStateOf(false) }
    var showQr      by rememberSaveable { mutableStateOf(false) }
    val appVersion  = remember {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?" }
        catch (e: Exception) { "?" }
    }

    LaunchedEffect(taskId) {
        task = viewModel.getTaskById(taskId)
        loading = false
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val t = task
    if (t == null) {
        // Tâche introuvable (supprimée entre-temps) → on revient à la liste
        LaunchedEffect(Unit) { onTaskMissing() }
        return
    }

    if (showSnooze) {
        SnoozeSheet(
            task = t,
            skip          = rememberSkipChoice(t) { viewModel.skipWithUndo(t); onBack() },
            onSnoozeUntil = { millis -> viewModel.snoozeUntil(t, millis); onBack() },
            onDismiss     = { showSnooze = false }
        )
    }

    if (showShare) {
        ShareTaskSheet(
            title     = t.title,
            onDismiss = { showShare = false },
            onSend    = { showShare = false; shareTaskAsText(context, t, checklistItems) },
            onShowQr  = {
                showShare = false
                if (QrCodes.fits(buildQrContent(context, t, checklistItems, appVersion).payload)) showQr = true
                else Toast.makeText(context, R.string.qr_too_long, Toast.LENGTH_LONG).show()
            }
        )
    }
    if (showQr) {
        // Carte de transfert (QR code + photo) : préparée à l'ouverture, suit la tâche affichée.
        val qrContent = remember(t, checklistItems) { buildQrContent(context, t, checklistItems, appVersion) }
        QrCodeDialog(title = t.title, content = qrContent, onDismiss = { showQr = false })
    }

    Scaffold(
        topBar = {
              TopAppBar(
                  title = { Text(stringResource(R.string.app_name)) },
                  navigationIcon = {
                      IconButton(onClick = onBack) {
                          Icon(Icons.AutoMirrored.Filled.ArrowBack,
                              contentDescription = stringResource(R.string.cd_back),
                              tint = MaterialTheme.colorScheme.onPrimaryContainer)
                      }
                  },
                  actions = {
                      IconButton(onClick = { showShare = true }) {
                          Icon(Icons.Filled.Share,
                              contentDescription = stringResource(R.string.cd_share),
                              tint = MaterialTheme.colorScheme.onPrimaryContainer)
                      }
                  },
                  colors = TopAppBarDefaults.topAppBarColors(
                      containerColor    = MaterialTheme.colorScheme.background,
                      titleContentColor = MaterialTheme.colorScheme.onBackground,
                      navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                  )
              )
        }
    ) { padding ->
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = PulseTaskLayout.contentWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PulseTaskLayout.pagePadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = MaterialTheme.shapes.large
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                        Icon(taskIcon(t.iconKey), contentDescription = null,
                            modifier = Modifier.size(48.dp).padding(12.dp))
                    }
                    Text(t.title, style = MaterialTheme.typography.headlineMedium)
                    Text(t.statusLabel(context), style = MaterialTheme.typography.labelLarge)
                    t.recurrenceLabel(context)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }

            // ── Note ─────────────────────────────────────────────────────────
            if (t.note.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(t.note, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp))
                }
            }

            // ── Checklist ────────────────────────────────────────────────────
            // Articles à faire d'abord, cochés (barrés) en bas. Toucher une ligne coche/décoche ;
            // « Fait » reste un geste séparé (jamais automatique quand tout est coché).
            if (checklistItems.isNotEmpty()) {
                val ordered = checklistItems.filter { !it.isChecked } + checklistItems.filter { it.isChecked }
                Column {
                    ordered.forEach { item ->
                        key(item.id) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = item.isChecked,
                                        role = Role.Checkbox,
                                        onValueChange = { viewModel.setChecklistItemChecked(item, it) }
                                    )
                                    .padding(vertical = 2.dp)
                            ) {
                                Checkbox(checked = item.isChecked, onCheckedChange = null,
                                    modifier = Modifier.padding(12.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (item.isChecked) TextDecoration.LineThrough else null,
                                    color = if (item.isChecked)
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    // Ajout rapide (une idée de dernière minute, même quand tout est déjà coché)
                    val submitNewItem = {
                        viewModel.addChecklistItems(t.id, newItemText.split('\n'))
                        newItemText = ""
                    }
                    // Même bouton que dans le formulaire (cohérence) ; un tap déplie le champ de saisie,
                    // qui reste ouvert pour enchaîner plusieurs ajouts et se referme s'il perd le
                    // focus sans rien contenir.
                    if (!addingItem) {
                        FilledTonalButton(
                            onClick = { addingItem = true },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.form_checklist_add))
                        }
                    } else {
                        val focusRequester = remember { FocusRequester() }
                        var hadFocus by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { focusRequester.requestFocus() }
                        OutlinedTextField(
                            value = newItemText,
                            onValueChange = { newItemText = it },
                            placeholder = { Text(stringResource(R.string.form_checklist_add)) },
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitNewItem() }),
                            trailingIcon = {
                                IconButton(onClick = submitNewItem, enabled = newItemText.isNotBlank()) {
                                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.form_checklist_add))
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .focusRequester(focusRequester)
                                .onFocusChanged { state ->
                                    if (state.isFocused) hadFocus = true
                                    else if (hadFocus && newItemText.isBlank()) addingItem = false
                                }
                        )
                    }
                }
            }

            // ── Pièce jointe : un élément de la tâche (le bon produit…), lue avant d'agir ───
            t.attachmentFileName?.let { name ->
                Spacer(Modifier.height(4.dp))
                AttachmentPhoto(fileName = name, maxHeight = 280.dp)
            }

            Spacer(Modifier.height(12.dp))

            // ── Actions ──────────────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // « Reporter » seulement quand il a un sens (pas pour une tâche « un jour » sans date,
                // en pause ou terminée) : sinon un bouton qui ne fait rien.
                if (TaskRules.canSnooze(t)) {
                    OutlinedButton(
                        onClick = { showSnooze = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Alarm, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_snooze))
                    }
                }
                Button(
                    onClick = { viewModel.markDoneWithUndo(t); onBack() },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.CheckCircle, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_done))
                }
            }
            TextButton(
                onClick = { onEdit(t.id) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Edit, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_edit))
            }

            // ── Astuce : le picto de la liste ouvre directement le formulaire. Affichée tant
            // que ce raccourci n'a pas servi 3 fois (un toucher accidentel ne suffit pas).
            if (showEditTip) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Outlined.Lightbulb, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.tip_edit_shortcut),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Fin d'année : place pour le sol enneigé, le dernier élément reste au-dessus.
        }
        // Sol enneigé et maison, en bas à droite.
      }
    }
}
