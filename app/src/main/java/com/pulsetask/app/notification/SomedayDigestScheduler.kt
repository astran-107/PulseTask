// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.pulsetask.app.data.AppPreference
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

internal const val DIGEST_INTERVAL_MS = 30L * 86_400_000L

// Use local 11:00 for delivery, but keep the minimum elapsed interval across DST.
internal fun nextDigestAt(last: Long, now: Long, zone: ZoneId): Long {
    val threshold = maxOf(now, last + DIGEST_INTERVAL_MS)
    val today = Instant.ofEpochMilli(threshold).atZone(zone).toLocalDate()
    val candidate = today.atTime(11, 0).atZone(zone)
    val first = candidate.toInstant().toEpochMilli()
    return if (first >= threshold && first > now) first
        else candidate.plusDays(1).toInstant().toEpochMilli()
}

object SomedayDigestScheduler {
    private const val WORK_NAME = "maintask_someday_digest"

    fun schedule(context: Context, keepExisting: Boolean = false) {
        val last = AppPreference.getLastSomedayDigestAt(context)
        val now = System.currentTimeMillis()
        val delay = nextDigestAt(last, now, ZoneId.systemDefault()) - now

        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SomedayDigestWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
        )
    }
}
