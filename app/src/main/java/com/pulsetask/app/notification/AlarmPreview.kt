// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.pulsetask.app.MainActivity
import com.pulsetask.app.R
import com.pulsetask.app.data.Task

internal object AlarmPreview {
    const val TASK_ID = -105
    const val ACTION = "com.pulsetask.app.action.PREVIEW_ALARM"

    fun ring(context: Context): Boolean {
        val task = Task(id = TASK_ID, title = context.getString(R.string.alarm_test_title),
            options = com.pulsetask.app.data.TaskOptions(delivery = com.pulsetask.app.data.Delivery.FULL_SCREEN),
            intervalDays = 1, lastDoneAt = 0, iconKey = "",
            note = context.getString(R.string.alarm_test_note))
        return AlarmService.start(context, task, task.note)
    }

    fun schedule(context: Context, delaySeconds: Int): Boolean {
        val manager = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) return false
        val trigger = PendingIntent.getBroadcast(context, 0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE)
        val show = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        return runCatching {
            manager.setAlarmClock(
                AlarmManager.AlarmClockInfo(System.currentTimeMillis() + delaySeconds * 1_000L, show), trigger
            )
        }.isSuccess
    }
}
