// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class SomedayDigestWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            SomedayDigestChecker.checkAndNotify(applicationContext)
        } catch (e: Exception) {
            android.util.Log.e("PulseTask", "Someday digest check failed", e)
        }
        SomedayDigestScheduler.schedule(applicationContext)
        return Result.success()
    }
}
