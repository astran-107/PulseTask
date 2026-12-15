// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import com.pulsetask.app.R

internal object AlarmDnd {
    const val CHANNEL = "maintask_ringing_dnd"

    fun hasAccess(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun channel(context: Context, options: AlarmOptions): String {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!options.bypassDnd || !manager.isNotificationPolicyAccessGranted) return AlarmService.CHANNEL

        return runCatching {
            // The alternate channel is audible. Use it only when Android is filtering
            // priority alarms and the normal alarm stream is excluded from that policy.
            if (manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                return AlarmService.CHANNEL
            }
            val policy = if (Build.VERSION.SDK_INT >= 30) manager.consolidatedNotificationPolicy
            else manager.notificationPolicy
            if (policy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0) {
                return AlarmService.CHANNEL
            }
            if (manager.getNotificationChannel(CHANNEL) == null) {
                val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                val channel = NotificationChannel(CHANNEL, context.getString(R.string.alarm_dnd_channel),
                    NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    setSound(AlarmSettings.soundUri(context, options.sound), attributes)
                    setBypassDnd(true)
                    enableVibration(options.vibrate)
                }
                manager.createNotificationChannel(channel)
            }
            val channel = manager.getNotificationChannel(CHANNEL)
            if (channel != null && channel.canBypassDnd() && channel.importance != NotificationManager.IMPORTANCE_NONE) {
                CHANNEL
            } else AlarmService.CHANNEL
        }.getOrDefault(AlarmService.CHANNEL)
    }
}
