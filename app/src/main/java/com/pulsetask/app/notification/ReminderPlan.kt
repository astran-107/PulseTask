// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.AnchoredRecurrence
import java.time.ZoneId
import com.pulsetask.app.data.EarlyOffset
import com.pulsetask.app.data.minimumGap
import com.pulsetask.app.data.fits
import com.pulsetask.app.data.Delivery
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.daysRemainingAt
import com.pulsetask.app.data.effectiveDueAt
import com.pulsetask.app.data.isOneShotDone
import com.pulsetask.app.data.isSnoozed
import com.pulsetask.app.data.localSnoozeDate

/** Un rappel à programmer : le jour J ([Kind.DUE]) ou en avance de [advanceDays] jours ([Kind.ADVANCE]). */
data class Reminder(val kind: Kind, val atMillis: Long, val advanceDays: Int = 0, val offsetKey: String = "") {
    enum class Kind { DUE, ADVANCE }
}

/**
 * Règles PURES des rappels (aucune dépendance Android, testables en JUnit) : quand sonne le rappel
 * d'une tâche, et quelles tâches en retard relancer. La programmation des alarmes elles-mêmes est
 * dans [NotificationScheduler].
 */
object ReminderPlan {

    fun hourFor(task: Task, globalHour: Int): Int = task.notifyHour.takeIf { it in 0..23 } ?: globalHour

    /** Une tâche a-t-elle des rappels ? Pas en pause, ni terminée, ni « Un jour » (sans date). */
    fun hasReminders(task: Task): Boolean =
        task.options.delivery != Delivery.NONE && task.archivedAt == 0L && !task.isDisabled && !task.isOneShotDone && !(task.recurrenceType == "ONE_SHOT" && task.targetDate == 0L)

    // Calendar offsets preserve wall time. Hours and minutes measure elapsed time across DST.
    fun remindersFor(task: Task, globalHour: Int, globalAdvance: String, nowMillis: Long): List<Reminder> {
        if (!hasReminders(task)) return emptyList()
        val zone = ZoneId.systemDefault()
        val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        val hour = hourFor(task, globalHour).coerceIn(0, 23)
        val minute = task.options.dueMinute
        val anchored = task.recurrenceStartDay != null && task.recurrenceType != "ONE_SHOT"
        fun due(day: java.time.LocalDate) = day.atTime(hour, minute).atZone(zone)
        val delayed = task.localSnoozeDate.takeIf { it > 0 }?.let { DateLogic.localDate(it, zone) }
        val fixed = when {
            !anchored -> DateLogic.localDate(task.effectiveDueAt, zone)
            delayed != null && due(delayed).isAfter(now) -> delayed
            else -> null
        }
        val raw = task.notifyAdvance.ifEmpty { globalAdvance }
        val legacy = raw.startsWith("J")
        val suppress = legacy && (if (anchored) fixed != null else task.isSnoozed)
        val offsets = if (suppress) emptyList() else EarlyOffset.parse(raw)

        val gap = if (offsets.isEmpty()) null else task.minimumGap()
        fun next(offset: EarlyOffset?): Reminder? {
            if (offset != null && !offset.fits(gap)) return null
            var date = fixed ?: AnchoredRecurrence.nextDate(task,
                maxOf(delayed?.plusDays(1) ?: now.toLocalDate(), now.toLocalDate()), zone) ?: return null
            // Always compute backwards from the actual occurrence. Adding a month
            // to Feb 28 does not recover a March 31 anniversary.
            repeat(3) {
                val main = due(date)
                val at = offset?.before(main) ?: main
                val separated = offset == null || gap == null || at.isAfter(due(date.minusDays(gap.toLong())))
                if (at.isAfter(now) && separated) {
                    return if (offset == null) Reminder(Reminder.Kind.DUE, at.toInstant().toEpochMilli())
                    else Reminder(Reminder.Kind.ADVANCE, at.toInstant().toEpochMilli(), offset.days,
                        if (legacy) "" else offset.key)
                }
                if (fixed != null) return null
                date = AnchoredRecurrence.nextDate(task, date.plusDays(1), zone) ?: return null
            }
            return null
        }
        return (listOfNotNull(next(null)) + offsets.mapNotNull { next(it) }).distinctBy { it.atMillis }
    }

    // ── Relance des tâches en retard ──────────────────────────────────────────

    /** Au-delà de ce nombre de tâches à relancer le même jour : une seule notification de résumé. */
    const val MAX_INDIVIDUAL_OVERDUE = 3

    /** Fréquences proposées dans les Réglages (en jours ; 0 = jamais). Par défaut : chaque jour. */
    const val OVERDUE_NEVER = 0
    const val OVERDUE_DEFAULT = 1

    /**
     * Tâches à relancer aujourd'hui, [everyDays] étant la fréquence choisie : celles en retard d'au
     * moins un jour (ni en pause, ni terminées, ni « Un jour », ni reportées à plus tard — même règle
     * que le filtre « Aujourd'hui »), dont le nombre de jours de retard est un multiple de la
     * fréquence (tous les 3 jours : 3, 6, 9 jours de retard…). Les tâches du jour sont exclues : leur
     * rappel du jour J vient de sonner. Triées du plus ancien retard au plus récent.
     */
    fun overdueToRemind(tasks: List<Task>, nowMillis: Long, everyDays: Int): List<Task> {
        if (everyDays <= 0) return emptyList()
        // Compute the calendar distance once per eligible task, including across DST.
        return tasks.mapNotNull { task ->
            if (!hasReminders(task) || task.alarmSnoozedUntil != 0L) return@mapNotNull null
            val remaining = task.daysRemainingAt(nowMillis)
            if (remaining < 0 && remaining % everyDays == 0) task to remaining else null
        }.sortedBy { it.second }.map { it.first }
    }

    /** Prochain contrôle des retards : aujourd'hui à [hour]h s'il n'est pas encore passé, sinon demain. */
    fun nextOverdueCheck(hour: Int, nowMillis: Long): Long {
        val today = DateLogic.atHour(nowMillis, hour)
        return if (today > nowMillis) today else DateLogic.atHour(DateLogic.addCalendarDays(nowMillis, 1), hour)
    }
}
