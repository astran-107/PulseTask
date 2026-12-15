// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar

/** « Passer cette fois » (TaskRules.skipOccurrence). Octobre 2026 : lundis 5, 12, 19, 26 ; jeudis 1, 8, 15, 22, 29. */
class TaskSkipTest {

    private val wed7 = ms(PARIS, 2026, 10, 7, 10)   // mercredi 7 octobre 2026, 10h

    private fun local(millis: Long): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(ZoneId.of(PARIS)).toLocalDateTime()

    private fun weekly(vararg days: Int, lastDoneAt: Long, snoozedUntil: Long = 0L) = Task(
        title = "t", intervalDays = 7, lastDoneAt = lastDoneAt, iconKey = "home", recurrenceType = "WEEKLY",
        weekDays = days.fold(0) { acc, d -> acc or (1 shl d) }, snoozedUntil = snoozedUntil
    )

    private fun monthly(monthDays: Int, lastDoneAt: Long) = Task(
        title = "t", intervalDays = 30, lastDoneAt = lastDoneAt, iconKey = "home",
        recurrenceType = "MONTHLY", monthDays = monthDays
    )

    private fun everyDays(n: Int, lastDoneAt: Long) = Task(
        title = "t", intervalDays = n, lastDoneAt = lastDoneAt, iconKey = "home", recurrenceType = "DAYS"
    )

    /** Échéance après « Passer », et vérifie au passage qu'il ne reste aucun report. */
    private fun dueAfterSkip(t: Task, now: Long): LocalDateTime {
        val skipped = TaskRules.skipOccurrence(t, now)!!
        assertEquals(0L, skipped.snoozedUntil)
        assertFalse(skipped.isSnoozed)
        return local(skipped.effectiveDueAt)
    }

    // ── Hebdomadaire ────────────────────────────────────────────────────────

    @Test fun `hebdo - occurrence a venir - on passe a la semaine suivante`() = withTimeZone(PARIS) {
        val t = weekly(Calendar.MONDAY, lastDoneAt = ms(PARIS, 2026, 10, 5, 18))   // due lundi 12
        assertEquals(LocalDateTime.of(2026, 10, 12, 0, 0), local(t.effectiveDueAt))
        assertEquals(LocalDateTime.of(2026, 10, 19, 0, 0), dueAfterSkip(t, wed7))
        assertEquals(TaskRules.SkipKind.WEEK, TaskRules.skipKind(t))
    }

    @Test fun `hebdo - en retard - lundi suivant`() = withTimeZone(PARIS) {
        val t = weekly(Calendar.MONDAY, lastDoneAt = ms(PARIS, 2026, 9, 28, 9))   // due lundi 5, on est mercredi 7
        assertEquals(LocalDateTime.of(2026, 10, 12, 0, 0), dueAfterSkip(t, wed7))
    }

    @Test fun `hebdo - en retard de plusieurs semaines - prochaine apres aujourd'hui`() = withTimeZone(PARIS) {
        val t = weekly(Calendar.MONDAY, lastDoneAt = ms(PARIS, 2026, 9, 14, 9))   // due lundi 21 septembre
        assertEquals(LocalDateTime.of(2026, 10, 12, 0, 0), dueAfterSkip(t, wed7))
    }

    @Test fun `hebdo - due aujourd'hui - semaine suivante`() = withTimeZone(PARIS) {
        val t = weekly(Calendar.MONDAY, lastDoneAt = ms(PARIS, 2026, 10, 5, 9))   // due lundi 12
        assertEquals(LocalDateTime.of(2026, 10, 19, 0, 0), dueAfterSkip(t, ms(PARIS, 2026, 10, 12, 10)))
    }

    @Test fun `hebdo lundi et jeudi - on ne passe que la prochaine`() = withTimeZone(PARIS) {
        val t = weekly(Calendar.MONDAY, Calendar.THURSDAY, lastDoneAt = ms(PARIS, 2026, 10, 5, 9))   // due jeudi 8
        assertEquals(LocalDateTime.of(2026, 10, 12, 0, 0), dueAfterSkip(t, wed7))
        assertEquals(TaskRules.SkipKind.ONCE, TaskRules.skipKind(t))
    }

    @Test fun `tache reportee - le report est efface, la regle reprend apres lui`() = withTimeZone(PARIS) {
        // Lundi 12 reporté au jeudi 15 → passer → lundi 19 (et non le 12 ni le 15).
        val t = weekly(Calendar.MONDAY, lastDoneAt = ms(PARIS, 2026, 10, 5, 9), snoozedUntil = ms(PARIS, 2026, 10, 15))
        assertEquals(LocalDateTime.of(2026, 10, 19, 0, 0), dueAfterSkip(t, wed7))
    }

    // ── Mensuel ─────────────────────────────────────────────────────────────

    @Test fun `mensuel le 5 - fait le 4, passe le 5 - prochaine le 5 novembre`() = withTimeZone(PARIS) {
        // Le cas de l'utilisateur : homebrew tous les 5, fait en avance le 4 → le 5 reste dû → « Passer ».
        val t = monthly(1 shl 5, lastDoneAt = ms(PARIS, 2026, 10, 4, 20))
        assertEquals(LocalDateTime.of(2026, 10, 5, 0, 0), local(t.effectiveDueAt))
        assertEquals(LocalDateTime.of(2026, 11, 5, 0, 0), dueAfterSkip(t, ms(PARIS, 2026, 10, 5, 9)))
        assertEquals(TaskRules.SkipKind.MONTH, TaskRules.skipKind(t))
    }

    @Test fun `mensuel dernier jour du mois`() = withTimeZone(PARIS) {
        val t = monthly(1, lastDoneAt = ms(PARIS, 2026, 9, 30, 9))   // due samedi 31 octobre
        assertEquals(LocalDateTime.of(2026, 11, 30, 0, 0), dueAfterSkip(t, wed7))
    }

    // ── Tous les N jours ────────────────────────────────────────────────────

    @Test fun `tous les 30 jours - on garde le rythme`() = withTimeZone(PARIS) {
        val t = everyDays(30, lastDoneAt = ms(PARIS, 2026, 9, 20, 10))   // due 20 octobre 10h
        assertEquals(LocalDateTime.of(2026, 11, 19, 10, 0), dueAfterSkip(t, wed7))
        assertEquals(TaskRules.SkipKind.ONCE, TaskRules.skipKind(t))
    }

    @Test fun `tous les 7 jours en retard de plusieurs periodes - meme rythme, apres aujourd'hui`() = withTimeZone(PARIS) {
        // Occurrences : 8, 15, 22, 29 septembre, 6 octobre, 13 octobre → la première après le 7 = le 13.
        val t = everyDays(7, lastDoneAt = ms(PARIS, 2026, 9, 1, 9))
        assertEquals(LocalDateTime.of(2026, 10, 13, 9, 0), dueAfterSkip(t, wed7))
    }

    @Test fun `tous les jours a travers le changement d'heure`() = withTimeZone(PARIS) {
        // 25 octobre 2026 : jour de 25 h. Due le 25 à 0h30 → passer → le 26 à 0h30 (pas 23h30 le 25).
        val t = everyDays(1, lastDoneAt = ms(PARIS, 2026, 10, 24, 0, 30))
        assertEquals(LocalDateTime.of(2026, 10, 26, 0, 30), dueAfterSkip(t, ms(PARIS, 2026, 10, 25, 10)))
    }

    // ── Quand passer n'a pas de sens ────────────────────────────────────────

    @Test fun `ni ponctuelle, ni en pause, ni intervalle nul`() = withTimeZone(PARIS) {
        val oneShot = Task(title = "t", intervalDays = 0, lastDoneAt = 0L, iconKey = "home",
            recurrenceType = "ONE_SHOT", targetDate = ms(PARIS, 2026, 10, 12))
        assertNull(TaskRules.skipOccurrence(oneShot, wed7))
        assertNull(TaskRules.skipOccurrence(weekly(Calendar.MONDAY, lastDoneAt = wed7).copy(isDisabled = true), wed7))
        assertNull(TaskRules.skipOccurrence(everyDays(0, lastDoneAt = wed7), wed7))
    }
}
