// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.NotificationManager
import android.content.Context
import com.pulsetask.app.data.Delivery
import com.pulsetask.app.data.Task
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import com.pulsetask.app.R

data class AlarmOptions(
    val sound: String,
    val minutes: Int,
    val maximumVolume: Boolean,
    val speakTitle: Boolean,
    val vibrate: Boolean,
    val keepScreenOn: Boolean,
    val showNameOnLockScreen: Boolean,
    val showNoteOnLockScreen: Boolean,
    val fullScreen: Boolean,
    val wakeScreen: Boolean,
    val speakWhileLocked: Boolean,
    val bypassDnd: Boolean
)

object AlarmSettings {
    const val PILLSOS = "pillsos"
    const val SYSTEM = "system"
    const val ENABLED = "enabled"
    const val SOUND = "sound"
    const val MINUTES = "minutes"
    const val MAXIMUM = "maximum"
    const val SPEAK = "speak"
    const val SNOOZE_MINUTES = "snooze_minutes"
    const val VIBRATE = "vibrate"
    const val KEEP_SCREEN_ON = "keep_screen_on"
    const val SHOW_LOCKED_NAME = "show_locked_name"
    const val SHOW_LOCKED_NOTE = "show_locked_note"
    const val FULL_SCREEN = "full_screen"
    const val WAKE_SCREEN = "wake_screen"
    const val SPEAK_LOCKED = "speak_locked"
    const val BYPASS_DND = "bypass_dnd"

    fun preferences(context: Context) = context.getSharedPreferences("alarm_settings", Context.MODE_PRIVATE)

    fun enabled(context: Context) = preferences(context).getBoolean(ENABLED, false)

    fun read(context: Context): AlarmOptions = with(preferences(context)) {
        AlarmOptions(
            getString(SOUND, PILLSOS) ?: PILLSOS,
            getInt(MINUTES, 5).coerceIn(1, 20),
            getBoolean(MAXIMUM, false),
            getBoolean(SPEAK, false),
            getBoolean(VIBRATE, true),
            getBoolean(KEEP_SCREEN_ON, true),
            getBoolean(SHOW_LOCKED_NAME, getBoolean("show_locked_details", false)),
            getBoolean(SHOW_LOCKED_NOTE, false),
            getBoolean(FULL_SCREEN, true),
            getBoolean(WAKE_SCREEN, true),
            getBoolean(SPEAK_LOCKED, false),
            getBoolean(BYPASS_DND, false)
        )
    }

    fun legacyMode(context: Context): Delivery = when {
        !enabled(context) -> Delivery.NOTIFICATION
        read(context).fullScreen -> Delivery.FULL_SCREEN
        else -> Delivery.ALARM
    }

    fun forTask(context: Context, task: Task): AlarmOptions {
        val defaults = read(context)
        val options = task.options
        return defaults.copy(
            sound = options.taskSound ?: defaults.sound,
            vibrate = options.taskVibrate ?: defaults.vibrate,
            minutes = options.alarmMinutes ?: defaults.minutes,
            fullScreen = options.delivery == Delivery.FULL_SCREEN
        )
    }

    fun snoozeMinutes(context: Context): Int =
        AlarmSnooze.normalize(preferences(context).getInt(SNOOZE_MINUTES, AlarmSnooze.DEFAULT_MINUTES))

    fun snoozeDurationLabel(context: Context, minutes: Int): String {
        val hours = minutes / 60
        val remainder = minutes % 60
        if (hours == 0) return context.getString(R.string.alarm_snooze_minutes, remainder)
        val hourLabel = context.resources.getQuantityString(R.plurals.alarm_snooze_hours, hours, hours)
        return if (remainder == 0) hourLabel
        else context.getString(R.string.alarm_snooze_mixed, hourLabel, remainder)
    }

    fun snoozeLabel(context: Context, minutes: Int): String =
        context.getString(R.string.alarm_snooze_action, snoozeDurationLabel(context, minutes))

    fun soundUri(context: Context, sound: String): Uri = when (sound) {
        PILLSOS -> bundledSound(context)
        SYSTEM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        else -> sound.toUri()
    }

    fun bundledSound(context: Context): Uri =
        "android.resource://${context.packageName}/${R.raw.pillsos_alarm}".toUri()

    fun canShowFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
}
