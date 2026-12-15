// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.Context
import androidx.core.content.edit

object NotificationPreference {

    private const val PREF_NAME = "maintask_prefs"
    private const val KEY_HOUR    = "notification_hour"
    private const val KEY_ADVANCE = "notification_advance"
    private const val KEY_OVERDUE_EVERY = "overdue_reminder_every_days"

    fun getHour(context: Context): Int =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_HOUR, 11).coerceIn(0, 23)

    fun getAdvance(context: Context): String =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ADVANCE, "J3") ?: "J3"

    fun save(context: Context, hour: Int, advance: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit {
            putInt(KEY_HOUR, hour)
            putString(KEY_ADVANCE, advance)
        }
    }

    /** Relance des tâches en retard : tous les N jours (1, 3, 7), 0 = jamais. Chaque jour par défaut. */
    fun getOverdueEvery(context: Context): Int =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_OVERDUE_EVERY, ReminderPlan.OVERDUE_DEFAULT)

    fun setOverdueEvery(context: Context, days: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit { putInt(KEY_OVERDUE_EVERY, days) }
    }
}
