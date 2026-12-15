// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.launch
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.saveable.rememberSaveable
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsetask.app.R
import com.pulsetask.app.backup.BackupManager
import com.pulsetask.app.backup.UnsupportedBackupVersionException
import com.pulsetask.app.data.AppPreference
import com.pulsetask.app.notification.NotificationPreference
import com.pulsetask.app.notification.NotificationScheduler
import com.pulsetask.app.ui.theme.AppTheme
import com.pulsetask.app.ui.theme.PulseTaskLayout
import com.pulsetask.app.viewmodel.TaskViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.core.content.edit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: TaskViewModel = viewModel(),
    currentTheme: AppTheme = AppTheme.SYSTEM,
    onThemeChange: (AppTheme) -> Unit = {},
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val resources = LocalResources.current


    var swipeEnabled by remember { mutableStateOf(AppPreference.isSwipeEnabled(context)) }
    var systemBackup by remember { mutableStateOf(AppPreference.isSystemBackupEnabled(context)) }
    var selOverdue by remember { mutableIntStateOf(NotificationPreference.getOverdueEvery(context)) }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    val categoryScroll = rememberScrollState()
    val pendingImport by viewModel.pendingImport.collectAsState()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        // TaskViewModel.exportBackup). Le toast n'apparaît qu'une fois l'export réellement terminé.
        viewModel.exportBackup(uri) { ok ->
            Toast.makeText(
                context,
                resources.getString(if (ok) R.string.toast_export_success else R.string.toast_export_error),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* accordée ou non — l'import a déjà eu lieu */ }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.prepareImport(uri) { e ->
            if (e is UnsupportedBackupVersionException) {
                Toast.makeText(context, resources.getString(R.string.toast_import_version_error), Toast.LENGTH_LONG).show()
            } else if (BackupManager.isOutOfSpace(e)) {
                Toast.makeText(context, resources.getString(R.string.toast_import_no_space), Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, resources.getString(R.string.toast_file_invalid), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Keep the frequently opened controls in the same window. No permission
    // queries or notification channel setup are needed for alarm preferences.
    val sheet = rememberStandardBottomSheetState()
    val scope = rememberCoroutineScope()
    val alarmVisible by remember(sheet) {
        derivedStateOf { sheet.currentValue == SheetValue.Expanded || sheet.targetValue == SheetValue.Expanded }
    }
    val closeAlarm: () -> Unit = { scope.launch { sheet.partialExpand() } }
    BottomSheetScaffold(
        scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheet),
        sheetPeekHeight = 0.dp,
        sheetDragHandle = {
            Box(Modifier.statusBarsPadding()) { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
        },
        sheetContent = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.settings_page_lock), style = MaterialTheme.typography.headlineSmall)
                AlarmBehaviorSettings()
                TextButton(onClick = closeAlarm) { Text("Done") }
            }
        }
    ) {
        val open = alarmVisible
        BackHandler(enabled = open, onBack = closeAlarm)
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                modifier = if (open) Modifier.clearAndSetSemantics {} else Modifier,
                topBar = {
                      TopAppBar(
                          title = { Text(stringResource(R.string.menu_settings)) },
                          navigationIcon = {
                              IconButton(onClick = onBack) {
                                  Icon(Icons.AutoMirrored.Filled.ArrowBack,
                                      contentDescription = stringResource(R.string.cd_back),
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = PulseTaskLayout.contentWidth)
                        .fillMaxWidth()
                        .verticalScroll(categoryScroll)
                        .padding(horizontal = PulseTaskLayout.pagePadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    SettingsPanel(R.string.settings_page_general) {
                        PreferenceSwitch(stringResource(R.string.settings_swipe_label), swipeEnabled,
                            stringResource(R.string.settings_swipe_hint)) {
                            swipeEnabled = it
                            AppPreference.setSwipeEnabled(context, it)
                        }
                        val themes = AppTheme.entries
                        PreferenceLink(stringResource(R.string.settings_section_theme), stringResource(currentTheme.labelResId)) {
                            choice = "theme"
                        }
                        if (choice == "theme") SettingsChoices(R.string.settings_section_theme,
                            themes.map { stringResource(it.labelResId) }, themes.indexOf(currentTheme),
                            onDismiss = { choice = null }) {
                            onThemeChange(themes[it])
                            choice = null
                        }
                    }
                    SettingsPanel(R.string.settings_page_notifications) {
                        val summary = when (selOverdue) {
                            0 -> "Off"
                            1 -> "Every day"
                            else -> "Every $selOverdue days"
                        }
                        PreferenceLink(stringResource(R.string.settings_overdue_label), summary) { choice = "overdue" }
                        if (choice == "overdue") IntervalDialog("Overdue reminders", selOverdue,
                            listOf("Off" to 0, "Every day" to 1),
                            stringResource(R.string.settings_overdue_hint), { choice = null }) {
                            selOverdue = it
                            NotificationPreference.setOverdueEvery(context, it)
                            NotificationScheduler.scheduleOverdueCheck(context)
                            choice = null
                        }
                        for (destination in listOf(SettingsPage.LOCK_SCREEN, SettingsPage.PERMISSIONS)) {
                            PreferenceLink(stringResource(destination.title), stringResource(destination.summary), destination.icon) {
                                if (destination == SettingsPage.LOCK_SCREEN) scope.launch { sheet.expand() }
                                else page = destination
                            }
                        }
                    }
                    val backup = SettingsPage.BACKUP
                    PreferenceLink(stringResource(backup.title), stringResource(backup.summary), backup.icon) { page = backup }
                }
            }

            if (open) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                .clickable(onClickLabel = stringResource(R.string.btn_cancel), onClick = closeAlarm))
        }
    }

    page?.let { currentPage ->
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { page = null },
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(currentPage.title), style = MaterialTheme.typography.headlineSmall)
                when (currentPage) {
                    SettingsPage.BACKUP -> SettingsPanel(R.string.settings_section_backup) {

                        // Sauvegarde automatique d'Android (cloud) : désactivée par défaut, lue par
                        // PulseTaskBackupAgent au moment où Android lance une sauvegarde.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.settings_system_backup_label),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f))
                            Switch(
                                checked = systemBackup,
                                onCheckedChange = { systemBackup = it; AppPreference.setSystemBackupEnabled(context, it) }
                            )
                        }
                        Text(stringResource(R.string.settings_system_backup_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)

                        // Exporter / Importer : TOUJOURS les derniers éléments de la page (règle de l'utilisateur,
                        // y compris cet avertissement (le fichier exporté est lisible par qui le récupère).
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.settings_export_not_encrypted),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val sdf = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault())
                                exportLauncher.launchOrToast(context, "pulsetask_${sdf.format(Date())}.zip")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Backup, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.menu_export))
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { importLauncher.launchOrToast(context, arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Restore, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.menu_import))
                        }
                        }
                    SettingsPage.PERMISSIONS -> AlarmPermissionSettings()
                    SettingsPage.LOCK_SCREEN -> Unit
                }
                TextButton(onClick = { page = null }) { Text("Done") }
            }
        }
    }

    pendingImport?.let { preview ->
        AlertDialog(
            onDismissRequest = { viewModel.discardImport() },
            title = { Text(stringResource(R.string.import_dialog_title)) },
            text  = { Text(pluralStringResource(R.plurals.import_dialog_message, preview.taskCount, preview.taskCount)) },
            confirmButton = {
                TextButton(onClick = {
                    // L'import est atomique et se fait hors du thread principal : le résultat (et le
                    // toast) n'arrivent qu'une fois réellement terminé, ou en cas d'échec rien n'a changé.
                    viewModel.importBackup { result ->
                        result
                            .onSuccess { restoredTheme ->
                                restoredTheme?.let(onThemeChange)   // applique le thème importé tout de suite
                                swipeEnabled = AppPreference.isSwipeEnabled(context)
                                systemBackup = AppPreference.isSystemBackupEnabled(context)
                                selOverdue = NotificationPreference.getOverdueEvery(context)
                                Toast.makeText(context, resources.getString(R.string.toast_import_success), Toast.LENGTH_SHORT).show()
                                // Propose d'activer les notifs si l'import a créé des tâches
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                                        != PackageManager.PERMISSION_GRANTED) {
                                    context.getSharedPreferences("maintask_prefs", Context.MODE_PRIVATE)
                                        .edit { putBoolean("notif_requested", true) }
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            .onFailure { e ->
                                val msg = if (BackupManager.isOutOfSpace(e)) R.string.toast_import_no_space
                                          else R.string.toast_import_error
                                Toast.makeText(context, resources.getString(msg), Toast.LENGTH_LONG).show()
                            }
                    }
                }) { Text(stringResource(R.string.btn_import)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.discardImport() }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}


