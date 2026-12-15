// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar

class TaskDatesTest {

    private fun task(
        recurrence: String, lastDoneAt: Long, intervalDays: Int = 0, weekDays: Int = 0,
        monthDays: Int = 0, targetDate: Long = 0L
    ) = Task(
        title = "t", intervalDays = intervalDays, lastDoneAt = lastDoneAt, iconKey = "home",
        recurrenceType = recurrence, weekDays = weekDays, monthDays = monthDays, targetDate = targetDate
    )

    private fun local(millis: Long): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(ZoneId.of(PARIS)).toLocalDateTime()

    // ── DAYS ────────────────────────────────────────────────────────────────

    @Test fun `tous les N jours tombe sur le bon jour a travers l'heure d'ete`() = withTimeZone(PARIS) {
        // Fait le 25 mars à 23h30, tous les 7 jours → 1er avril 23h30 (l'ancien +168 h donnait le 2 avril 00h30)
        val t = task("DAYS", ms(PARIS, 2026, 3, 25, 23, 30), intervalDays = 7)
        assertEquals(LocalDateTime.of(2026, 4, 1, 23, 30), local(t.nextDueAt))
    }

    @Test fun `jours restants d'une echeance situee apres le changement d'heure`() = withTimeZone(PARIS) {
        val t = task("DAYS", ms(PARIS, 2026, 3, 25, 12), intervalDays = 7)   // due le 1er avril
        assertEquals(5, t.daysRemainingAt(ms(PARIS, 2026, 3, 27, 9)))        // l'ancien calcul affichait 4
        assertEquals(0, t.daysRemainingAt(ms(PARIS, 2026, 4, 1, 8)))
        assertEquals(-2, t.daysRemainingAt(ms(PARIS, 2026, 4, 3, 8)))
    }

    @Test fun `tous les jours`() = withTimeZone(PARIS) {
        val t = task("DAYS", ms(PARIS, 2026, 3, 28, 22), intervalDays = 1)
        assertEquals(LocalDateTime.of(2026, 3, 29, 22, 0), local(t.nextDueAt))
    }

    // ── WEEKLY ──────────────────────────────────────────────────────────────

    @Test fun `hebdomadaire sans jours = 7 jours calendaires`() = withTimeZone(PARIS) {
        val t = task("WEEKLY", ms(PARIS, 2026, 3, 25, 23, 30))
        assertEquals(LocalDateTime.of(2026, 4, 1, 23, 30), local(t.nextDueAt))
    }

    @Test fun `hebdomadaire le samedi`() = withTimeZone(PARIS) {
        val t = task("WEEKLY", ms(PARIS, 2026, 10, 3, 18), weekDays = 1 shl Calendar.SATURDAY)
        assertEquals(LocalDateTime.of(2026, 10, 10, 0, 0), local(t.nextDueAt))
    }

    @Test fun `hebdomadaire le dimanche du changement d'heure`() = withTimeZone(PARIS) {
        val t = task("WEEKLY", ms(PARIS, 2026, 3, 28, 12), weekDays = 1 shl Calendar.SUNDAY)
        assertEquals(LocalDateTime.of(2026, 3, 29, 0, 0), local(t.nextDueAt))
        assertEquals(1, t.daysRemainingAt(ms(PARIS, 2026, 3, 28, 18)))
    }

    // ── MONTHLY ─────────────────────────────────────────────────────────────

    @Test fun `mensuel sans jours = 30 jours calendaires`() = withTimeZone(PARIS) {
        val t = task("MONTHLY", ms(PARIS, 2026, 3, 15, 10))
        assertEquals(LocalDateTime.of(2026, 4, 14, 10, 0), local(t.nextDueAt))
    }

    @Test fun `mensuel le 31 saute les mois trop courts`() = withTimeZone(PARIS) {
        val t = task("MONTHLY", ms(PARIS, 2026, 1, 31, 10), monthDays = 1 shl 31)
        assertEquals(LocalDateTime.of(2026, 3, 31, 0, 0), local(t.nextDueAt))
    }

    @Test fun `mensuel dernier jour du mois en fevrier`() = withTimeZone(PARIS) {
        val t = task("MONTHLY", ms(PARIS, 2026, 2, 10, 10), monthDays = 1)
        assertEquals(LocalDateTime.of(2026, 2, 28, 0, 0), local(t.nextDueAt))
    }

    // ── ONE_SHOT ────────────────────────────────────────────────────────────

    @Test fun `ponctuelle avec date`() = withTimeZone(PARIS) {
        val target = ms(PARIS, 2026, 10, 20, 0)
        val t = task("ONE_SHOT", lastDoneAt = 0L, targetDate = target)
        assertEquals(target, t.nextDueAt)
        assertEquals(3, t.daysRemainingAt(ms(PARIS, 2026, 10, 17, 14)))
    }

    @Test fun `ponctuelle sans date (un jour) n'a pas d'echeance`() = withTimeZone(PARIS) {
        val t = task("ONE_SHOT", lastDoneAt = 0L)
        assertEquals(Long.MAX_VALUE / 2, t.nextDueAt)
        assertEquals(Int.MAX_VALUE, t.daysRemainingAt(ms(PARIS, 2026, 10, 17, 14)))
    }

    @Test fun `ponctuelle terminee`() = withTimeZone(PARIS) {
        val done = ms(PARIS, 2026, 10, 12, 9)
        val t = task("ONE_SHOT", lastDoneAt = done, targetDate = ms(PARIS, 2026, 10, 10, 0))
        assertEquals(true, t.isOneShotDone)
        assertEquals(done, t.nextDueAt)
    }
}
