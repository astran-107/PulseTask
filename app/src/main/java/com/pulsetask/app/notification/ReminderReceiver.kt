// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Réveil d'une alarme programmée par [NotificationScheduler] : rappel d'une tâche, ou contrôle
 *  quotidien des retards (puis programmation du suivant). Non exporté : seules nos alarmes l'appellent. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    AlarmPreview.ACTION -> AlarmPreview.ring(appContext)
                    ACTION_TASK_REMINDER -> {
                        val taskId = intent.getIntExtra(EXTRA_TASK_ID, -1)
                        val kind = runCatching { Reminder.Kind.valueOf(intent.getStringExtra(EXTRA_KIND) ?: "") }
                            .getOrDefault(Reminder.Kind.DUE)
                        if (taskId != -1) {
                            val snoozeDeadline = intent.getLongExtra(EXTRA_SNOOZE_DEADLINE, 0L)
                            if (snoozeDeadline > 0L) {
                                ReminderNotifier.showSnoozedReminder(appContext, taskId, snoozeDeadline)
                            } else {
                                ReminderNotifier.showTaskReminder(
                                    appContext, taskId, kind, intent.getIntExtra(EXTRA_ADVANCE_DAYS, 0),
                                    intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L),
                                    intent.data?.pathSegments?.firstOrNull() == "later"
                                )
                            }
                        }
                    }
                    ACTION_OVERDUE_CHECK -> {
                        ReminderNotifier.remindOverdue(appContext)
                        NotificationScheduler.scheduleOverdueCheck(appContext)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TASK_REMINDER = "com.pulsetask.app.action.TASK_REMINDER"
        const val ACTION_OVERDUE_CHECK = "com.pulsetask.app.action.OVERDUE_CHECK"
        const val EXTRA_TASK_ID      = "task_id"
        const val EXTRA_KIND         = "kind"
        const val EXTRA_SCHEDULED_AT = "scheduled_at"
        const val EXTRA_SNOOZE_DEADLINE = "snooze_deadline"
        const val EXTRA_ADVANCE_DAYS = "advance_days"
    }
}
