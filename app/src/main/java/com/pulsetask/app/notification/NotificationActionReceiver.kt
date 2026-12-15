// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import com.pulsetask.app.data.TaskActions
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.widget.PulseTaskWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Gère les boutons "Fait" / "Reporter +1j" des notifications.
 * Délègue à [TaskActions] — la même logique que dans l'appli (liste, page d'actions).
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getIntExtra(EXTRA_TASK_ID, -1)
        if (taskId == -1) return
        val action = intent.action ?: return

        if (intent.hasExtra(AlarmService.EXTRA_SESSION) &&
            !AlarmService.claim(taskId, intent.getLongExtra(AlarmService.EXTRA_SESSION, 0L))) return
        val requestedAt = System.currentTimeMillis()
        if (action == AlarmService.ACTION_STOP) {
            NotificationHelper.dismiss(context, taskId)
            return
        }

        // Retire la notification affichée
        NotificationHelper.dismiss(context, taskId)

        val pending    = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db   = TaskDatabase.getInstance(appContext)
                val task = db.taskDao().getById(taskId)?.takeIf(ReminderPlan::hasReminders) ?: return@launch

                // « Fait » et « Reporter » : exactement la même logique (atomique) que dans l'appli.
                val actions = TaskActions(appContext, db)
                when (action) {
                    ACTION_DONE   -> actions.markDone(taskId)
                    ACTION_SNOOZE -> actions.snooze(taskId, 1)
                    ACTION_ALARM_SNOOZE -> {
                        val minutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, AlarmSettings.snoozeMinutes(appContext))
                        actions.snoozeAlarm(taskId, minutes, requestedAt)
                    }
                    ACTION_LATER -> {
                        // Ne touche pas au statut de la tâche : juste un rappel supplémentaire à 18h.
                        NotificationScheduler.scheduleLaterToday(appContext, task)
                    }
                }

                try { PulseTaskWidget().updateAll(appContext) } catch (_: Exception) {}
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DONE   = "com.pulsetask.app.action.DONE"
        const val ACTION_SNOOZE = "com.pulsetask.app.action.SNOOZE"
        const val ACTION_ALARM_SNOOZE = "com.pulsetask.app.action.SNOOZE_ALARM"
        const val EXTRA_SNOOZE_MINUTES = "snooze_minutes"
        const val ACTION_LATER  = "com.pulsetask.app.action.LATER"
        const val EXTRA_TASK_ID = "task_id"
    }
}
