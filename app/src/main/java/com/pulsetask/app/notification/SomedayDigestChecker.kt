// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.Context
import com.pulsetask.app.data.AppPreference
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.data.isOneShotDone

object SomedayDigestChecker {

    suspend fun checkAndNotify(context: Context) {
        val lastAt = AppPreference.getLastSomedayDigestAt(context)
        if (System.currentTimeMillis() - lastAt < DIGEST_INTERVAL_MS) return

        val tasks = TaskDatabase.getInstance(context).taskDao().undatedTasks()
        val somedayCount = tasks.count {
            it.recurrenceType == "ONE_SHOT" && it.targetDate == 0L &&
                it.options.delivery != com.pulsetask.app.data.Delivery.NONE && !it.isOneShotDone && !it.isDisabled
        }
        if (somedayCount > 0) {
            NotificationHelper.showSomedayDigest(context, somedayCount)
        }
        AppPreference.setLastSomedayDigestAt(context, System.currentTimeMillis())
    }
}
