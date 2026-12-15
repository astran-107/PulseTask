// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.EarlyOffset

/**
 * Programmation des rappels par des ALARMES (AlarmManager), autorisées à sonner pendant la veille
 * du téléphone. Jusqu'à la 4.3.0, c'étaient des tâches de fond WorkManager : pendant la veille,
 * Android les repoussait au prochain réveil (rappel de 11h affiché à 11h11, au déverrouillage).
 * Les heures sont calculées par [ReminderPlan] ; ce qui s'affiche au réveil, par [ReminderNotifier].
 * Une alarme par tâche et par sorte (jour J, avance, « Plus tard ») + une alarme quotidienne pour
 * la relance des retards. Les alarmes ne survivent pas à un redémarrage ni à une mise à jour de
 * l'appli : [TimeChangeReceiver] les reprogramme ([resyncAll]), comme au lancement de l'appli.
 */
object NotificationScheduler {

    private const val KIND_DUE     = "due"
    private const val KIND_ADVANCE = "advance"
    private const val KIND_LATER   = "later"
    private const val KIND_ALARM_SNOOZE = "alarm-snooze"

    private fun Reminder.slot() = when {
        kind == Reminder.Kind.DUE -> KIND_DUE
        offsetKey.isEmpty() -> KIND_ADVANCE
        else -> "early-$offsetKey"
    }

    private fun plan(context: Context, task: Task, now: Long) =
        ReminderPlan.remindersFor(task, NotificationPreference.getHour(context),
            NotificationPreference.getAdvance(context), now).associateBy { it.slot() }

    fun scheduleForTask(context: Context, task: Task, previous: Task? = null) {
        // An offset edit must leave unrelated pending intents (including snooze) alone.
        if (previous != null && previous.copy(notifyAdvance = task.notifyAdvance) == task) {
            if (previous.notifyAdvance != task.notifyAdvance && task.alarmSnoozedUntil == 0L) {
                val now = System.currentTimeMillis()
                val old = plan(context, previous, now)
                val updated = plan(context, task, now)
                val obsolete = (slots(previous) - slots(task)) + (old.keys - updated.keys)
                obsolete.forEach { cancelSlot(context, task.id, it) }
                updated.forEach { (slot, reminder) ->
                    if (old[slot] != reminder) schedule(context, task, reminder)
                }
            }
            return
        }
        cancelForTask(context, previous ?: task)
        enqueue(context, task)
    }

    fun resyncAll(context: Context, tasks: List<Task>) {
        tasks.forEach { if (ReminderPlan.hasReminders(it)) enqueue(context, it) else cancelForTask(context, it) }
        scheduleOverdueCheck(context)
    }

    private fun schedule(context: Context, task: Task, reminder: Reminder) {
        val intent = taskIntent(context, task.id, reminder.slot(), reminder.kind, reminder.advanceDays)
        val delivery = EarlyOffset.parse(reminder.offsetKey).firstOrNull()?.delivery ?: task.options.delivery
        setAlarm(context, intent, reminder.atMillis, delivery.rings)
    }

    private fun enqueue(context: Context, task: Task) {
        if (!ReminderPlan.hasReminders(task)) return
        if (task.alarmSnoozedUntil > 0L) {
            val intent = taskIntent(context, task.id, KIND_ALARM_SNOOZE, Reminder.Kind.DUE, 0)
                .putExtra(ReminderReceiver.EXTRA_SNOOZE_DEADLINE, task.alarmSnoozedUntil)
            setAlarm(context, intent, maxOf(task.alarmSnoozedUntil, System.currentTimeMillis() + 1_000L),
                task.options.delivery.rings)
            return
        }
        plan(context, task, System.currentTimeMillis()).values.forEach { schedule(context, task, it) }
    }

    fun onReminderDelivered(context: Context, task: Task) {
        if (task.recurrenceStartDay != null) enqueue(context, task)
    }

    private fun slots(task: Task) = EarlyOffset.parse(task.notifyAdvance).map { "early-" + it.key }.toSet() +
        setOf(KIND_DUE, KIND_ADVANCE, KIND_LATER, KIND_ALARM_SNOOZE)

    private fun cancelSlot(context: Context, id: Int, slot: String) {
        cancelAlarm(context, taskIntent(context, id, slot, Reminder.Kind.DUE, 0))
    }

    fun cancelForTask(context: Context, task: Task) {
        AlarmService.cancel(task.id)
        slots(task).forEach { cancelSlot(context, task.id, it) }
    }

    /** Bouton notif « Plus tard (18h) » : reprogramme UN rappel à 18h aujourd'hui, sans toucher
     *  au statut de la tâche (pas de snoozedUntil). Annulé automatiquement par cancelForTask
     *  si la tâche est faite/modifiée/supprimée entre-temps, comme les autres rappels. */
    fun scheduleLaterToday(context: Context, task: Task) {
        if (!ReminderPlan.hasReminders(task)) return
        val now = System.currentTimeMillis()
        val target = DateLogic.atHour(now, 18)
        if (target <= now || plan(context, task, now).values.any { it.atMillis == target }) return
        setAlarm(context, taskIntent(context, task.id, KIND_LATER, Reminder.Kind.DUE, 0), target, task.options.delivery.rings)
    }

    /** Contrôle quotidien des retards, à l'heure des rappels des Réglages ; annulé si la relance
     *  est désactivée. Reprogrammé par [ReminderReceiver] après chaque passage. */
    fun scheduleOverdueCheck(context: Context) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_OVERDUE_CHECK
            data = "pulsetask://reminder/overdue".toUri()
        }
        if (NotificationPreference.getOverdueEvery(context) <= ReminderPlan.OVERDUE_NEVER) {
            cancelAlarm(context, intent)
            return
        }
        setAlarm(context, intent,
            ReminderPlan.nextOverdueCheck(NotificationPreference.getHour(context), System.currentTimeMillis()))
    }

    // Une alarme distincte par tâche et par sorte : l'adresse (data) les distingue, les extras non.
    private fun taskIntent(context: Context, taskId: Int, alarm: String, kind: Reminder.Kind, advanceDays: Int) =
        Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_TASK_REMINDER
            data = "pulsetask://reminder/$alarm/$taskId".toUri()
            putExtra(ReminderReceiver.EXTRA_TASK_ID, taskId)
            putExtra(ReminderReceiver.EXTRA_KIND, kind.name)
            putExtra(ReminderReceiver.EXTRA_ADVANCE_DAYS, advanceDays)
        }

    private fun pendingFor(context: Context, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /**
     * Alarme à l'heure pile, même en veille (permission « alarmes exactes » : USE_EXACT_ALARM dès
     * Android 13, prévue pour les applis de rappels et accordée à l'installation ; SCHEDULE_EXACT_ALARM
     * sous Android 12, que l'utilisateur peut retirer). Sans elle, alarme non exacte autorisée en
     * veille : à quelques minutes près, plutôt que rien.
     */
    private fun setAlarm(context: Context, intent: Intent, atMillis: Long, ringing: Boolean = false) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingFor(context, intent.putExtra(ReminderReceiver.EXTRA_SCHEDULED_AT, atMillis))
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                if (ringing) {
                    val show = Intent(context, com.pulsetask.app.MainActivity::class.java)
                    val showIntent = PendingIntent.getActivity(context, 0, show, PendingIntent.FLAG_IMMUTABLE)
                    alarms.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, showIntent), pending)
                } else {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
                }
                return
            }
        } catch (_: SecurityException) {
            // Access can be revoked between checking and scheduling.
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
    }

    private fun cancelAlarm(context: Context, intent: Intent) {
        val existing = PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(existing)
        existing.cancel()
    }
}
