// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import com.pulsetask.app.PARIS
import com.pulsetask.app.data.Task
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class CalendarLogicTest {

    private fun task(
        recurrence: String, lastDoneAt: Long = 0L, intervalDays: Int = 0, weekDays: Int = 0,
        monthDays: Int = 0, targetDate: Long = 0L, snoozedUntil: Long = 0L
    ) = Task(
        title = "t", intervalDays = intervalDays, lastDoneAt = lastDoneAt, iconKey = "home",
        recurrenceType = recurrence, weekDays = weekDays, monthDays = monthDays, targetDate = targetDate,
        snoozedUntil = snoozedUntil
    )

    // Mois : 0 = janvier (convention Calendar)
    private val OCT = 9
    private val NOV = 10

    @Test fun `tous les 7 jours a travers le passage a l'heure d'hiver`() = withTimeZone(PARIS) {
        // Fait le 20 octobre à 00h30 : l'ancienne méthode (pas de 168 h) décalait toutes les occurrences
        // d'un jour après le 25 octobre (le 26 au lieu du 27, etc.).
        val t = task("DAYS", lastDoneAt = ms(PARIS, 2026, 10, 20, 0, 30), intervalDays = 7)
        assertEquals(listOf(27), t.occurrencesInMonth(2026, OCT))
        assertEquals(listOf(3, 10, 17, 24), t.occurrencesInMonth(2026, NOV))
    }

    @Test fun `un mois avant la derniere realisation est vide`() = withTimeZone(PARIS) {
        val t = task("DAYS", lastDoneAt = ms(PARIS, 2026, 10, 20, 9), intervalDays = 7)
        assertEquals(emptyList<Int>(), t.occurrencesInMonth(2026, 8))   // septembre
    }

    @Test fun `tous les jours`() = withTimeZone(PARIS) {
        val t = task("DAYS", lastDoneAt = ms(PARIS, 2026, 10, 29, 9), intervalDays = 1)
        assertEquals(listOf(30, 31), t.occurrencesInMonth(2026, OCT))
        assertEquals((1..30).toList(), t.occurrencesInMonth(2026, NOV))
    }

    @Test fun `hebdomadaire les samedis d'octobre`() = withTimeZone(PARIS) {
        val t = task("WEEKLY", weekDays = 1 shl Calendar.SATURDAY)
        assertEquals(listOf(3, 10, 17, 24, 31), t.occurrencesInMonth(2026, OCT))
    }

    @Test fun `mensuel le 1er et le dernier jour en fevrier (28 jours)`() = withTimeZone(PARIS) {
        val t = task("MONTHLY", monthDays = (1 shl 1) or 1)
        assertEquals(listOf(1, 28), t.occurrencesInMonth(2026, 1))
    }

    @Test fun `ponctuelle datee`() = withTimeZone(PARIS) {
        val t = task("ONE_SHOT", targetDate = ms(PARIS, 2026, 10, 8, 0))
        assertEquals(listOf(8), t.occurrencesInMonth(2026, OCT))
        assertEquals(emptyList<Int>(), t.occurrencesInMonth(2026, NOV))
    }

    @Test fun `ponctuelle sans date`() = withTimeZone(PARIS) {
        assertEquals(emptyList<Int>(), task("ONE_SHOT").occurrencesInMonth(2026, OCT))
    }

    // ── Tâches reportées : le calendrier suit le report (avant : il l'ignorait) ──

    @Test fun `ponctuelle reportee - affichee au jour du report`() = withTimeZone(PARIS) {
        val t = task("ONE_SHOT", targetDate = ms(PARIS, 2026, 10, 12), snoozedUntil = ms(PARIS, 2026, 10, 15))
        assertEquals(listOf(15), t.occurrencesInMonth(2026, OCT))
    }

    @Test fun `hebdomadaire reportee - rien avant le report, la regle reprend apres`() = withTimeZone(PARIS) {
        // Tous les lundis (5, 12, 19, 26 oct.), prochaine échéance lundi 12, reportée au jeudi 22.
        val t = task("WEEKLY", lastDoneAt = ms(PARIS, 2026, 10, 6, 10), weekDays = 1 shl Calendar.MONDAY,
            snoozedUntil = ms(PARIS, 2026, 10, 22))
        assertEquals(listOf(22, 26), t.occurrencesInMonth(2026, OCT))
        assertEquals(listOf(2, 9, 16, 23, 30), t.occurrencesInMonth(2026, NOV))
        // reportée au mardi 3 novembre : plus rien en octobre
        val later = t.copy(snoozedUntil = ms(PARIS, 2026, 11, 3))
        assertEquals(emptyList<Int>(), later.occurrencesInMonth(2026, OCT))
        assertEquals(listOf(3, 9, 16, 23, 30), later.occurrencesInMonth(2026, NOV))
    }

    @Test fun `tous les 7 jours reportee - on repart du jour du report`() = withTimeZone(PARIS) {
        // Faite le 1er → due le 8, reportée au 10 → 10, 17, 24, 31 puis 7, 14… novembre.
        val t = task("DAYS", lastDoneAt = ms(PARIS, 2026, 10, 1, 9), intervalDays = 7, snoozedUntil = ms(PARIS, 2026, 10, 10))
        assertEquals(listOf(10, 17, 24, 31), t.occurrencesInMonth(2026, OCT))
        assertEquals(listOf(7, 14, 21, 28), t.occurrencesInMonth(2026, NOV))
    }
}
