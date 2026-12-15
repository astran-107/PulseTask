// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pulsetask.app.notification.MidnightScheduler

class WidgetRefreshWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            PulseTaskWidget().updateAll(applicationContext)
        } catch (e: Exception) {
            android.util.Log.e("PulseTask", "Midnight widget refresh failed", e)
        }
        MidnightScheduler.schedule(applicationContext)
        return Result.success()
    }
}
