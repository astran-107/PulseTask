// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.core.content.edit
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.pulsetask.app.R
import com.pulsetask.app.notification.AlarmDnd
import com.pulsetask.app.notification.AlarmPreview
import com.pulsetask.app.notification.AlarmService
import com.pulsetask.app.notification.AlarmSettings

@Composable
internal fun AlarmBehaviorSettings() {
    val context = LocalContext.current
    val settings = remember { AlarmSettings.preferences(context) }
    var options by remember { mutableStateOf(AlarmSettings.read(context)) }
    fun setSwitch(key: String, selected: Boolean) {
        settings.edit { putBoolean(key, selected) }
        options = AlarmSettings.read(context)
    }

    SettingsPanel(R.string.settings_alarm_vibration_voice) {
        PreferenceSwitch(stringResource(R.string.alarm_max_volume), options.maximumVolume,
            stringResource(R.string.settings_alarm_volume_hint)) { setSwitch(AlarmSettings.MAXIMUM, it) }
        PreferenceSwitch(stringResource(R.string.alarm_speak), options.speakTitle) { setSwitch(AlarmSettings.SPEAK, it) }
        if (options.speakTitle) {
            PreferenceSwitch(stringResource(R.string.alarm_speak_locked), options.speakWhileLocked) {
                setSwitch(AlarmSettings.SPEAK_LOCKED, it)
            }
        }
    }
    SettingsPanel(R.string.settings_alarm_behavior) {
        PreferenceSwitch(stringResource(R.string.alarm_wake_screen), options.wakeScreen) { setSwitch(AlarmSettings.WAKE_SCREEN, it) }
        PreferenceSwitch(stringResource(R.string.alarm_keep_awake), options.keepScreenOn) { setSwitch(AlarmSettings.KEEP_SCREEN_ON, it) }
    }
    SettingsPanel(R.string.settings_alarm_privacy) {
        PreferenceSwitch(stringResource(R.string.alarm_show_locked_name), options.showNameOnLockScreen) {
            setSwitch(AlarmSettings.SHOW_LOCKED_NAME, it)
        }
        PreferenceSwitch(stringResource(R.string.alarm_show_locked_note), options.showNoteOnLockScreen) {
            setSwitch(AlarmSettings.SHOW_LOCKED_NOTE, it)
        }
    }
}

@Composable
internal fun AlarmPermissionSettings() {
    val context = LocalContext.current
    var bypassDnd by remember(context) { mutableStateOf(AlarmSettings.read(context).bypassDnd) }
    var testStatus by remember { mutableIntStateOf(0) }
    var hasDndAccess by remember { mutableStateOf(false) }
    var canNotify by remember { mutableStateOf(false) }
    var canFullScreen by remember { mutableStateOf(false) }
    var canExact by remember { mutableStateOf(false) }
    var channelHigh by remember { mutableStateOf(false) }
    val packageUri = remember { Uri.fromParts("package", context.packageName, null) }

    LifecycleResumeEffect(context) {
        AlarmService.ensureChannel(context)
        canNotify = NotificationManagerCompat.from(context).areNotificationsEnabled()
        hasDndAccess = AlarmDnd.hasAccess(context)
        canFullScreen = AlarmSettings.canShowFullScreen(context)
        canExact = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        channelHigh = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(AlarmService.CHANNEL)?.let { it.importance >= NotificationManager.IMPORTANCE_HIGH } == true
        onPauseOrDispose { }
    }

    fun openSettings(action: String, uri: Uri? = packageUri) {
        try {
            context.startActivity(Intent(action, uri).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                if (action == Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS) {
                    putExtra(Settings.EXTRA_CHANNEL_ID, AlarmService.CHANNEL)
                }
            })
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
        }
    }

    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val accessGranted = stringResource(R.string.settings_access_granted)
    val accessNeeded = stringResource(R.string.settings_access_needed)
    fun status(granted: Boolean) = if (granted) accessGranted else accessNeeded

    SettingsPanel(R.string.settings_alarm_permissions) {
        PreferenceLink(stringResource(R.string.notification_access), status(canNotify)) {
            val prefs = context.getSharedPreferences("maintask_prefs", android.content.Context.MODE_PRIVATE)
            if (!canNotify && Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("notif_requested", false)) {
                prefs.edit { putBoolean("notif_requested", true) }
                requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, null)
        }
        PreferenceLink(stringResource(R.string.alarm_full_screen), status(canFullScreen), enabled = Build.VERSION.SDK_INT >= 34) {
            if (Build.VERSION.SDK_INT >= 34) openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
        }
        PreferenceLink(stringResource(R.string.settings_exact_title), status(canExact), enabled = Build.VERSION.SDK_INT in 31..32) {
            if (Build.VERSION.SDK_INT >= 31) openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
        }
        PreferenceLink(stringResource(R.string.alarm_channel),
            stringResource(if (channelHigh) R.string.settings_channel_high else R.string.settings_channel_low)) {
            openSettings(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, null)
        }
    }
    SettingsPanel(R.string.settings_alarm_dnd) {
        PreferenceSwitch(stringResource(R.string.alarm_bypass_dnd), bypassDnd,
            stringResource(R.string.alarm_dnd_limit)) {
            bypassDnd = it
            AlarmSettings.preferences(context).edit { putBoolean(AlarmSettings.BYPASS_DND, it) }
            if (it && !hasDndAccess) openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, null)
        }
        PreferenceLink(stringResource(R.string.alarm_dnd_manage), status(hasDndAccess)) {
            openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, null)
        }
    }
    SettingsPanel(R.string.alarm_test_title) {
        PreferenceLink(stringResource(R.string.alarm_test_now), stringResource(R.string.settings_test_audio_hint),
            enabled = canNotify) {
            testStatus = if (AlarmPreview.ring(context)) 0 else R.string.alarm_test_unavailable
        }
        listOf(15 to R.string.alarm_test_delayed, 30 to R.string.settings_test_30).forEach { (seconds, label) ->
            PreferenceLink(stringResource(label), stringResource(R.string.settings_test_locked_hint),
                enabled = canNotify && canExact) {
                testStatus = if (AlarmPreview.schedule(context, seconds)) R.string.alarm_test_scheduled
                else R.string.alarm_test_unavailable
            }
        }
        if (!canNotify || !canExact) Text(stringResource(R.string.test_needs_access))
        if (testStatus != 0) Text(stringResource(testStatus), style = MaterialTheme.typography.bodyMedium)
    }
}
