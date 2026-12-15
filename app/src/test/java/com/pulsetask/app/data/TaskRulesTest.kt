// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class TaskRulesTest {

    private fun local(millis: Long): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(ZoneId.of(PARIS)).toLocalDateTime()

    private fun dated(due: Long, snoozedUntil: Long = 0L, recurrence: String = "ONE_SHOT") = Task(
        title = "t", intervalDays = 0, lastDoneAt = 0L, iconKey = "home",
        recurrenceType = recurrence, targetDate = due, snoozedUntil = snoozedUntil
    )

    private val now = ms(PARIS, 2026, 10, 7, 10)   // 7 octobre 2026, 10h

    // ── Quand le report a un sens ───────────────────────────────────────────

    @Test fun `report possible sur une tache datee ou recurrente`() {
        assertTrue(TaskRules.canSnooze(dated(ms(PARIS, 2026, 10, 12))))
        assertTrue(TaskRules.canSnooze(Task(title = "t", intervalDays = 3, lastDoneAt = now, iconKey = "home", recurrenceType = "DAYS")))
    }

    @Test fun `pas de report pour une tache un jour sans date`() {
        assertFalse(TaskRules.canSnooze(dated(0L)))
        assertNull(TaskRules.snoozeTarget(dated(0L), 1, now))   // et surtout pas de débordement de date
    }

    @Test fun `pas de report pour une tache en pause ou terminee`() {
        assertFalse(TaskRules.canSnooze(dated(ms(PARIS, 2026, 10, 12)).copy(isDisabled = true)))
        assertFalse(TaskRules.canSnooze(dated(ms(PARIS, 2026, 10, 5)).copy(lastDoneAt = ms(PARIS, 2026, 10, 6))))
    }

    // ── Règle « décaler l'échéance » ────────────────────────────────────────

    // Un report est un JOUR (minuit local), comme une date d'échéance.
    @Test fun `tache en retard - N jours a partir d'aujourd'hui`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 5))   // en retard de 2 jours
        assertEquals(LocalDateTime.of(2026, 10, 8, 0, 0), local(TaskRules.snoozeTarget(t, 1, now)!!))
        assertEquals(LocalDateTime.of(2026, 10, 14, 0, 0), local(TaskRules.snoozeTarget(t, 7, now)!!))
    }

    @Test fun `tache du jour - N jours a partir d'aujourd'hui`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 7, 0))
        assertEquals(LocalDateTime.of(2026, 10, 8, 0, 0), local(TaskRules.snoozeTarget(t, 1, now)!!))
    }

    @Test fun `tache a venir - l'echeance est decalee de N jours - avant elle ne faisait rien`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 12))   // due dans 5 jours
        // L'ancienne règle (maintenant + 3 j = 10 octobre) tombait AVANT l'échéance : rien ne changeait.
        assertEquals(LocalDateTime.of(2026, 10, 15, 0, 0), local(TaskRules.snoozeTarget(t, 3, now)!!))
    }

    @Test fun `deja reportee - on repousse encore`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 5), snoozedUntil = ms(PARIS, 2026, 10, 10))
        assertEquals(LocalDateTime.of(2026, 10, 12, 0, 0), local(TaskRules.snoozeTarget(t, 2, now)!!))
    }

    @Test fun `le report est toujours efficace`() = withTimeZone(PARIS) {
        listOf(ms(PARIS, 2026, 9, 1), ms(PARIS, 2026, 10, 7, 0), ms(PARIS, 2026, 10, 8), ms(PARIS, 2026, 12, 25)).forEach { due ->
            val t = dated(due)
            val target = TaskRules.snoozeTarget(t, 1, now)
            assertNotNull(target)
            assertTrue("doit dépasser l'échéance et le présent : due=$due", target!! > t.nextDueAt && target > now)
            // …donc la tâche est bien « reportée » au sens de l'appli
            assertTrue(t.copy(snoozedUntil = target).isSnoozed)
        }
    }

    @Test fun `durees nulles ou negatives refusees`() {
        assertNull(TaskRules.snoozeTarget(dated(ms(PARIS, 2026, 10, 12)), 0, now))
        assertNull(TaskRules.snoozeTarget(dated(ms(PARIS, 2026, 10, 12)), -2, now))
    }

    @Test fun `le jour du changement d'heure`() = withTimeZone(PARIS) {
        // 28 mars 2026 23h30, report de 1 jour → le 29 (jour de 23 h). 24 h plus tard tomberait le 30 à 0h30.
        val t = dated(ms(PARIS, 2026, 3, 27))
        val target = TaskRules.snoozeTarget(t, 1, ms(PARIS, 2026, 3, 28, 23, 30))!!
        assertEquals(LocalDateTime.of(2026, 3, 29, 0, 0), local(target))
    }

    // ── Le report EST l'échéance, y compris le jour même et après ──────────

    @Test fun `le report ne s'evapore pas le jour du report`() = withTimeZone(PARIS) {
        // Due le 12, reportée de 3 jours le 7 → le 15. Avant : le 15 au matin, la tâche
        // réapparaissait « en retard de 3 jours » depuis le 12.
        val t = dated(ms(PARIS, 2026, 10, 12))
        val reported = t.copy(snoozedUntil = TaskRules.snoozeTarget(t, 3, now)!!)
        assertEquals(1, reported.daysRemainingAt(ms(PARIS, 2026, 10, 14, 20)))
        assertEquals(0, reported.daysRemainingAt(ms(PARIS, 2026, 10, 15, 8)))
        assertEquals(-1, reported.daysRemainingAt(ms(PARIS, 2026, 10, 16, 8)))   // en retard depuis le report
        assertTrue(reported.isSnoozed)
    }

    @Test fun `report d'une ancienne version avec une heure - meme regle`() = withTimeZone(PARIS) {
        // 3.x stockait « maintenant + N × 24 h » (avec l'heure) : le jour compte, pas l'heure.
        val t = dated(ms(PARIS, 2026, 10, 5)).copy(snoozedUntil = ms(PARIS, 2026, 10, 8, 10, 30))
        assertEquals(0, t.daysRemainingAt(ms(PARIS, 2026, 10, 8, 18)))
        assertEquals(ms(PARIS, 2026, 10, 8, 10, 30), t.effectiveDueAt)
    }

    @Test fun `apres Fait le report ne compte plus`() = withTimeZone(PARIS) {
        // « Fait » efface snoozedUntil ; et un report antérieur à la nouvelle échéance est ignoré.
        val t = Task(title = "t", intervalDays = 7, lastDoneAt = ms(PARIS, 2026, 10, 7, 9), iconKey = "home",
            recurrenceType = "DAYS", snoozedUntil = ms(PARIS, 2026, 10, 10))
        assertFalse(t.isSnoozed)
        assertEquals(ms(PARIS, 2026, 10, 14, 9), t.effectiveDueAt)
    }

    // ── « Reporter jusqu'au… » : première date valable ──────────────────────

    @Test fun `premiere date valable - demain pour une tache en retard ou du jour`() = withTimeZone(PARIS) {
        val tomorrow = ms(PARIS, 2026, 10, 8, 0)
        assertEquals(tomorrow, TaskRules.minSnoozeDate(dated(ms(PARIS, 2026, 10, 5)), now))
        assertEquals(tomorrow, TaskRules.minSnoozeDate(dated(ms(PARIS, 2026, 10, 7, 0)), now))
    }

    @Test fun `premiere date valable - le lendemain de l'echeance pour une tache a venir`() = withTimeZone(PARIS) {
        assertEquals(ms(PARIS, 2026, 10, 13, 0), TaskRules.minSnoozeDate(dated(ms(PARIS, 2026, 10, 12)), now))
    }

    @Test fun `premiere date valable - apres un report existant`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 5), snoozedUntil = ms(PARIS, 2026, 10, 10))
        assertEquals(ms(PARIS, 2026, 10, 11, 0), TaskRules.minSnoozeDate(t, now))
    }

    @Test fun `validation d'une date choisie`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 12))
        assertFalse(TaskRules.isValidSnoozeDate(t, ms(PARIS, 2026, 10, 12, 0), now))   // le jour même de l'échéance : ne repousse rien
        assertFalse(TaskRules.isValidSnoozeDate(t, ms(PARIS, 2026, 10, 9, 0), now))    // avant l'échéance
        assertTrue(TaskRules.isValidSnoozeDate(t, ms(PARIS, 2026, 10, 13, 0), now))
        assertFalse(TaskRules.isValidSnoozeDate(dated(0L), ms(PARIS, 2026, 10, 13, 0), now))   // tâche « un jour »
    }

    // ── Enregistrement depuis le formulaire ─────────────────────────────────

    private fun recurring() = Task(
        title = "t", intervalDays = 7, lastDoneAt = ms(PARIS, 2026, 10, 1), iconKey = "home",
        recurrenceType = "DAYS", snoozedUntil = ms(PARIS, 2026, 10, 9)
    )

    @Test fun `recurrente vers ponctuelle ne reste pas terminee`() {
        val old = recurring()
        val edited = old.copy(recurrenceType = "ONE_SHOT", targetDate = ms(PARIS, 2026, 10, 20))
        val saved = TaskRules.normalizeOnSave(old, edited)
        assertEquals(0L, saved.lastDoneAt)
        assertEquals(0L, saved.snoozedUntil)
        assertFalse("ne doit pas apparaître comme terminée", saved.isOneShotDone)
        // sans la règle (comportement d'avant) :
        assertTrue(edited.isOneShotDone)
    }

    @Test fun `recurrente - modifier la note ou le titre garde le report`() = withTimeZone(PARIS) {
        val old = recurring()
        assertTrue(old.isSnoozed)
        // Le formulaire envoie la tâche avec ses champs modifiés (avant : snoozedUntil forcé à 0)
        val saved = TaskRules.normalizeOnSave(old, old.copy(note = "nouvelle note", snoozedUntil = 0L))
        assertEquals(old.snoozedUntil, saved.snoozedUntil)
        assertEquals("nouvelle note", saved.note)
        assertEquals(old, TaskRules.normalizeOnSave(old, old))
    }

    @Test fun `recurrente - changer la regle efface le report`() = withTimeZone(PARIS) {
        val old = recurring()
        assertEquals(0L, TaskRules.normalizeOnSave(old, old.copy(intervalDays = 3)).snoozedUntil)
        assertEquals(0L, TaskRules.normalizeOnSave(old, old.copy(recurrenceType = "WEEKLY", weekDays = 2)).snoozedUntil)
        val weekly = old.copy(recurrenceType = "WEEKLY", weekDays = 2)
        assertEquals(0L, TaskRules.normalizeOnSave(weekly, weekly.copy(weekDays = 4)).snoozedUntil)
    }

    @Test fun `ponctuelle reportee - le formulaire affiche le jour du report`() = withTimeZone(PARIS) {
        val t = dated(ms(PARIS, 2026, 10, 12), snoozedUntil = ms(PARIS, 2026, 10, 15))
        assertEquals(ms(PARIS, 2026, 10, 15), TaskRules.formDueDate(t))
        // report d'une ancienne version (avec une heure) → minuit de ce jour
        assertEquals(ms(PARIS, 2026, 10, 15), TaskRules.formDueDate(t.copy(snoozedUntil = ms(PARIS, 2026, 10, 15, 10, 30))))
        // sans report, terminée, ou « un jour » : la date telle quelle
        assertEquals(ms(PARIS, 2026, 10, 12), TaskRules.formDueDate(dated(ms(PARIS, 2026, 10, 12))))
        assertEquals(ms(PARIS, 2026, 10, 12), TaskRules.formDueDate(t.copy(lastDoneAt = ms(PARIS, 2026, 10, 13))))
        assertEquals(0L, TaskRules.formDueDate(dated(0L)))
    }

    @Test fun `ponctuelle reportee - date laissee telle quelle - rien ne change`() = withTimeZone(PARIS) {
        val old = dated(ms(PARIS, 2026, 10, 12), snoozedUntil = ms(PARIS, 2026, 10, 15))
        val fromForm = old.copy(title = "autre titre", targetDate = TaskRules.formDueDate(old), snoozedUntil = 0L)
        val saved = TaskRules.normalizeOnSave(old, fromForm)
        assertEquals(old.targetDate, saved.targetDate)
        assertEquals(old.snoozedUntil, saved.snoozedUntil)
        assertEquals("autre titre", saved.title)
        assertEquals(ms(PARIS, 2026, 10, 15), saved.effectiveDueAt)
    }

    @Test fun `ponctuelle reportee - nouvelle date choisie - elle remplace le report`() = withTimeZone(PARIS) {
        val old = dated(ms(PARIS, 2026, 10, 12), snoozedUntil = ms(PARIS, 2026, 10, 15))
        listOf(ms(PARIS, 2026, 10, 10), ms(PARIS, 2026, 10, 20)).forEach { chosen ->
            val saved = TaskRules.normalizeOnSave(old, old.copy(targetDate = chosen))
            assertEquals(chosen, saved.targetDate)
            assertEquals(0L, saved.snoozedUntil)
            assertEquals(chosen, saved.effectiveDueAt)
        }
    }

    @Test fun `ponctuelle vers recurrente efface le report`() = withTimeZone(PARIS) {
        val old = dated(ms(PARIS, 2026, 10, 12), snoozedUntil = ms(PARIS, 2026, 10, 15))
        assertEquals(0L, TaskRules.normalizeOnSave(old, old.copy(recurrenceType = "DAYS", intervalDays = 3)).snoozedUntil)
    }

    @Test fun `creation et ponctuelle non reportee inchangees`() = withTimeZone(PARIS) {
        val oneShot = dated(ms(PARIS, 2026, 10, 12))
        val created = oneShot.copy(id = 0)
        assertEquals(created, TaskRules.normalizeOnSave(null, created))
        val edited = oneShot.copy(targetDate = ms(PARIS, 2026, 10, 14))
        assertEquals(edited, TaskRules.normalizeOnSave(oneShot, edited))
        assertEquals(oneShot, TaskRules.normalizeOnSave(oneShot, oneShot))
    }

    @Test fun `ponctuelle terminee reste terminee tant qu'elle reste ponctuelle`() {
        val done = Task(title = "t", intervalDays = 0, lastDoneAt = 123L, iconKey = "home", recurrenceType = "ONE_SHOT")
        assertTrue(TaskRules.normalizeOnSave(done, done.copy(title = "autre")).isOneShotDone)
    }
}
