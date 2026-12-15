// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import com.pulsetask.app.data.Task

internal object AlarmSnooze {
    const val DEFAULT_MINUTES = 15
    const val MAX_MINUTES = 1_440
    val choices = listOf(5, 10, 15, 20, 30, 45, 60, 120)

    fun normalize(minutes: Int): Int = minutes.takeIf { it in 1..MAX_MINUTES } ?: DEFAULT_MINUTES

    fun customDuration(hours: Int, minutes: Int): Int? =
        if (hours in 0..24 && minutes in 0..59) {
            (hours * 60 + minutes).takeIf { it in 1..MAX_MINUTES }
        } else null

    fun apply(task: Task, minutes: Int, requestedAt: Long): Task? {
        if (!ReminderPlan.hasReminders(task)) return null
        // A redelivered action must not move an already scheduled snooze forward.
        if (task.alarmSnoozedUntil > requestedAt) return null
        return task.copy(alarmSnoozedUntil = requestedAt + normalize(minutes) * 60_000L)
    }
}
