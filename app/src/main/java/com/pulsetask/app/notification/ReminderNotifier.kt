// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.Context
import androidx.room.withTransaction
import com.pulsetask.app.R
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Delivery
import com.pulsetask.app.data.EarlyOffset
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.data.statusLabel

/** Ce qui s'affiche quand un rappel sonne (appelé par [ReminderReceiver]). */
object ReminderNotifier {

    /**
     * Rappel d'une tâche : jour J ([Reminder.Kind.DUE], aussi « Plus tard (18h) ») ou avance de
     * [advanceDays] jours. Filet de sécurité : le rappel a été programmé il y a des heures ou des
     * jours ; si la tâche n'existe plus (suppression, import qui remplace tout), est en pause ou
     * terminée, rien ne s'affiche — sinon notification fantôme dont le bouton « Fait » ne trouverait
     * plus rien. Titre relu en base (plus fiable que celui connu au moment de la programmation).
     */
    suspend fun showTaskReminder(context: Context, taskId: Int, kind: Reminder.Kind, advanceDays: Int,
        scheduledAt: Long = 0L, later: Boolean = false
    ) {
        val task = TaskDatabase.getInstance(context).taskDao().getById(taskId)
        if (task == null || !ReminderPlan.hasReminders(task) || task.alarmSnoozedUntil > 0L) return
        var offset: EarlyOffset? = null
        if (scheduledAt != 0L) {
            val now = System.currentTimeMillis()
            if (scheduledAt > now) return
            if (scheduledAt < DateLogic.startOfDay(now) || now - scheduledAt > 60 * 60_000L) {
                NotificationScheduler.onReminderDelivered(context, task)
                return
            }
            if (!later) {
                val match = ReminderPlan.remindersFor(task, NotificationPreference.getHour(context),
                    NotificationPreference.getAdvance(context), scheduledAt - 1L)
                    .find { it.kind == kind && it.atMillis == scheduledAt && it.advanceDays == advanceDays } ?: return
                offset = EarlyOffset.parse(match.offsetKey).firstOrNull()
            }
        }
        val body = when {
            offset != null -> "Early reminder · ${offset.label} before task time"
            kind == Reminder.Kind.ADVANCE && advanceDays == 1 -> context.getString(R.string.notification_body_tomorrow)
            kind == Reminder.Kind.ADVANCE -> context.resources.getQuantityString(R.plurals.notification_body_ndays, advanceDays, advanceDays)
            else -> context.getString(R.string.notification_body_today)
        }
        NotificationScheduler.onReminderDelivered(context, task)
        val delivery = offset?.delivery ?: task.options.delivery
        deliver(context, task.copy(options = task.options.copy(delivery = delivery)), body)
    }

    suspend fun showSnoozedReminder(context: Context, taskId: Int, deadline: Long) {
        if (deadline > System.currentTimeMillis()) return
        val db = TaskDatabase.getInstance(context)
        val task = db.withTransaction {
            val dao = db.taskDao()
            val current = dao.getById(taskId) ?: return@withTransaction null
            if (dao.consumeAlarmSnooze(taskId, deadline) != 1 || !ReminderPlan.hasReminders(current)) {
                return@withTransaction null
            }
            current.copy(alarmSnoozedUntil = 0L)
        } ?: return
        NotificationScheduler.scheduleForTask(context, task)
        if (System.currentTimeMillis() - deadline <= 60 * 60_000L) {
            deliver(context, task, context.getString(R.string.alarm_snoozed_reminder))
        }
    }

    private fun deliver(context: Context, task: Task, body: String) {
        val ringing = task.options.delivery.rings
        if (ringing && AlarmService.start(context, task, body)) return
        NotificationHelper.showNotification(context, task.id, task.title, body,
            silent = task.options.delivery == Delivery.SILENT, alarmControls = ringing,
            snoozeMinutes = task.options.snoozeMinutes ?: AlarmSettings.snoozeMinutes(context))
    }

    /**
     * Relance quotidienne des tâches en retard, selon la fréquence des Réglages
     * ([ReminderPlan.overdueToRemind]). Jusqu'à [ReminderPlan.MAX_INDIVIDUAL_OVERDUE] tâches : la
     * notification de chacune revient, avec ses boutons (même id : elle remplace celle encore
     * affichée, jamais de doublon), le texte disant depuis quand elle est en retard. Au-delà : un
     * seul résumé, pour ne pas inonder la barre de notifications.
     */
    suspend fun remindOverdue(context: Context) {
        val every = NotificationPreference.getOverdueEvery(context)
        if (every <= ReminderPlan.OVERDUE_NEVER) return
        val tasks = TaskDatabase.getInstance(context).taskDao().getAllTasksOnce()
        val late = ReminderPlan.overdueToRemind(tasks, System.currentTimeMillis(), every)
        if (late.isEmpty()) return
        if (late.size <= ReminderPlan.MAX_INDIVIDUAL_OVERDUE) {
            NotificationHelper.dismissOverdueSummary(context)   // celui d'un jour précédent serait périmé
            late.forEach { deliver(context, it, it.statusLabel(context)) }
        } else {
            NotificationHelper.showOverdueSummary(context, late.map { it.title }, late.all { it.options.delivery == Delivery.SILENT })
        }
    }
}
