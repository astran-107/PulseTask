// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import com.pulsetask.app.PARIS
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Task
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Heures des rappels et relance des retards. Mercredi 14 octobre 2026, 10h, Paris (heure générale : 11h). */
class ReminderPlanTest {

    private val now = ms(PARIS, 2026, 10, 14, 10)
    private val hour = 11

    private fun oneShot(day: Int, month: Int = 10, notifyHour: Int = -1, advance: String = "",
                        snoozedUntil: Long = 0L, disabled: Boolean = false, id: Int = 1) = Task(
        id = id, title = "t$id", intervalDays = 0, lastDoneAt = 0L, iconKey = "home",
        recurrenceType = "ONE_SHOT", targetDate = ms(PARIS, 2026, month, day),
        notifyHour = notifyHour, notifyAdvance = advance, snoozedUntil = snoozedUntil, isDisabled = disabled
    )

    private fun everyDays(n: Int, lastDone: Long, id: Int, disabled: Boolean = false, snoozedUntil: Long = 0L) = Task(
        id = id, title = "t$id", intervalDays = n, lastDoneAt = lastDone, iconKey = "home",
        recurrenceType = "DAYS", isDisabled = disabled, snoozedUntil = snoozedUntil
    )

    @Test fun `jour J et avance, a l'heure generale`() = withTimeZone(PARIS) {
        val r = ReminderPlan.remindersFor(oneShot(20), hour, "J3", now)
        assertEquals(listOf(
            Reminder(Reminder.Kind.DUE, ms(PARIS, 2026, 10, 20, 11)),
            Reminder(Reminder.Kind.ADVANCE, ms(PARIS, 2026, 10, 17, 11), 3)
        ), r)
    }

    @Test fun `heure et avance propres a la tache`() = withTimeZone(PARIS) {
        val r = ReminderPlan.remindersFor(oneShot(20, notifyHour = 8, advance = "J1"), hour, "J3", now)
        assertEquals(listOf(
            Reminder(Reminder.Kind.DUE, ms(PARIS, 2026, 10, 20, 8)),
            Reminder(Reminder.Kind.ADVANCE, ms(PARIS, 2026, 10, 19, 8), 1)
        ), r)
    }

    @Test fun `J0 - pas d'avance`() = withTimeZone(PARIS) {
        val r = ReminderPlan.remindersFor(oneShot(20, advance = "J0"), hour, "J3", now)
        assertEquals(listOf(Reminder(Reminder.Kind.DUE, ms(PARIS, 2026, 10, 20, 11))), r)
    }

    @Test fun `tache reportee - pas d'avance, rappel le jour du report`() = withTimeZone(PARIS) {
        val r = ReminderPlan.remindersFor(oneShot(15, snoozedUntil = ms(PARIS, 2026, 10, 22)), hour, "J3", now)
        assertEquals(listOf(Reminder(Reminder.Kind.DUE, ms(PARIS, 2026, 10, 22, 11))), r)
    }

    @Test fun `rappels deja passes - ignores`() = withTimeZone(PARIS) {
        // Due aujourd'hui : 11h encore à venir, l'avance (11 octobre) est passée.
        assertEquals(listOf(Reminder(Reminder.Kind.DUE, ms(PARIS, 2026, 10, 14, 11))),
            ReminderPlan.remindersFor(oneShot(14), hour, "J3", now))
        // Due aujourd'hui à 9h : déjà passé.
        assertTrue(ReminderPlan.remindersFor(oneShot(14, notifyHour = 9), hour, "J3", now).isEmpty())
    }

    @Test fun `pas de rappel - pause, Un jour`() = withTimeZone(PARIS) {
        assertTrue(ReminderPlan.remindersFor(oneShot(20, disabled = true), hour, "J3", now).isEmpty())
        val someday = oneShot(20).copy(targetDate = 0L)
        assertTrue(ReminderPlan.remindersFor(someday, hour, "J3", now).isEmpty())
    }

    @Test fun `avance en jours calendaires au passage a l'heure d'hiver`() = withTimeZone(PARIS) {
        // Échéance le 27 octobre (lendemain du changement d'heure du 25) : avance de 3 jours → le 24 à 11h.
        val r = ReminderPlan.remindersFor(oneShot(27), hour, "J3", now)
        assertEquals(ms(PARIS, 2026, 10, 24, 11), r.first { it.kind == Reminder.Kind.ADVANCE }.atMillis)
    }

    // ── Relance des retards ──

    // Tous les 7 jours, faite le (7 octobre - days) : due le (14 octobre - days), soit [days] jours de retard.
    private fun lateBy(days: Int, id: Int) =
        everyDays(7, DateLogic.addCalendarDays(ms(PARIS, 2026, 10, 7, 9), -days), id)

    @Test fun `relance chaque jour - toutes les taches en retard, du plus ancien au plus recent`() = withTimeZone(PARIS) {
        val tasks = listOf(lateBy(1, 1), lateBy(5, 2), lateBy(0, 3), lateBy(2, 4))
        assertEquals(listOf(2, 4, 1), ReminderPlan.overdueToRemind(tasks, now, 1).map { it.id })
    }

    @Test fun `relance tous les 3 jours ou chaque semaine - multiples de la frequence`() = withTimeZone(PARIS) {
        val tasks = (1..14).map { lateBy(it, it) }
        assertEquals(listOf(12, 9, 6, 3), ReminderPlan.overdueToRemind(tasks, now, 3).map { it.id })
        assertEquals(listOf(14, 7), ReminderPlan.overdueToRemind(tasks, now, 7).map { it.id })
    }

    @Test fun `pas de relance - jamais, pause, reportee a plus tard, du jour`() = withTimeZone(PARIS) {
        assertTrue(ReminderPlan.overdueToRemind(listOf(lateBy(2, 1)), now, ReminderPlan.OVERDUE_NEVER).isEmpty())
        val paused = everyDays(7, ms(PARIS, 2026, 10, 1, 9), 2, disabled = true)
        val snoozed = everyDays(7, ms(PARIS, 2026, 10, 1, 9), 3, snoozedUntil = ms(PARIS, 2026, 10, 16))
        assertTrue(ReminderPlan.overdueToRemind(listOf(paused, snoozed, lateBy(0, 4)), now, 1).isEmpty())
    }

    @Test fun `prochain controle des retards - aujourd'hui ou demain`() = withTimeZone(PARIS) {
        assertEquals(ms(PARIS, 2026, 10, 14, 11), ReminderPlan.nextOverdueCheck(11, now))
        assertEquals(ms(PARIS, 2026, 10, 15, 9), ReminderPlan.nextOverdueCheck(9, now))
        assertEquals(ms(PARIS, 2026, 10, 15, 10), ReminderPlan.nextOverdueCheck(10, now))   // 10h pile : déjà là
    }
}
