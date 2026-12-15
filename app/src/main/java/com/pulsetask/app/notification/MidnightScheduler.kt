// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import com.pulsetask.app.widget.PulseTaskWidgetReceiver
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.pulsetask.app.widget.WidgetRefreshWorker
import java.util.Calendar
import java.util.concurrent.TimeUnit

object MidnightScheduler {

    private const val WORK_NAME = "maintask_midnight_refresh"

    fun schedule(context: Context, keepExisting: Boolean = false) {
        val provider = ComponentName(context, PulseTaskWidgetReceiver::class.java)
        if (AppWidgetManager.getInstance(context).getAppWidgetIds(provider).isEmpty()) return
        val nextMidnight = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val delay = nextMidnight - System.currentTimeMillis()

        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}