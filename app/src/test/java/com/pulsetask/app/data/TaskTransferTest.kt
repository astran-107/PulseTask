// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import com.pulsetask.app.LOS_ANGELES
import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Calendar

/** Transfert complet d'une tâche par QR code. */
class TaskTransferTest {

    private val paris = ZoneId.of(PARIS)

    private fun task(
        recurrence: String, lastDoneAt: Long = 0L, intervalDays: Int = 0, weekDays: Int = 0,
        monthDays: Int = 0, targetDate: Long = 0L, note: String = "", hour: Int = -1, advance: String = ""
    ) = Task(
        title = "Courses", intervalDays = intervalDays, lastDoneAt = lastDoneAt, iconKey = "shopping",
        note = note, recurrenceType = recurrence, weekDays = weekDays, monthDays = monthDays,
        targetDate = targetDate, notifyHour = hour, notifyAdvance = advance
    )

    private fun ok(result: TaskTransfer.Result): TaskDraft =
        (result as? TaskTransfer.Result.Ok)?.draft ?: throw AssertionError("attendu Ok, reçu $result")

    @Test fun `aller-retour d'une tache hebdo avec liste, note, rappel et photo`() = withTimeZone(PARIS) {
        val mon = 1 shl Calendar.MONDAY
        val thu = 1 shl Calendar.THURSDAY
        val t = task("WEEKLY", lastDoneAt = ms(PARIS, 2026, 11, 3, 10), weekDays = mon or thu,
            note = "Carte fidélité : 1234\nRayon frais", hour = 9, advance = "J1")
        val items = listOf(DraftItem("Lait", false), DraftItem("Œufs", true))
        val text = TaskTransfer.encode(t, items, "4.5.0", photoAspect = 0.75f, zone = paris)
        assertTrue(text.startsWith(TaskTransfer.PREFIX))
        val d = ok(TaskTransfer.decode(text, paris))
        assertEquals("Courses", d.title)
        assertEquals("Carte fidélité : 1234\nRayon frais", d.note)
        assertEquals(items, d.items)
        assertEquals("shopping", d.iconKey)
        assertEquals("WEEKLY", d.recurrenceType)
        assertEquals(mon or thu, d.weekDays)
        assertEquals(ms(PARIS, 2026, 11, 5), d.dueAt)          // jeudi suivant le mardi 3
        assertEquals(9, d.notifyHour)
        assertEquals("J1", d.notifyAdvance)
        assertTrue(d.photoExpected)
        assertEquals(0.75f, d.photoAspect, 0.001f)
        assertFalse(d.senderOutdated)
    }

    @Test fun `tous les N jours, ponctuelle datee, un jour, reglages par defaut`() = withTimeZone(PARIS) {
        val days = ok(TaskTransfer.decode(TaskTransfer.encode(
            task("DAYS", lastDoneAt = ms(PARIS, 2026, 9, 1, 18), intervalDays = 180), emptyList(), "4.5.0", null, paris), paris))
        assertEquals(180, days.intervalDays)
        assertEquals(ms(PARIS, 2027, 2, 28), days.dueAt)
        assertEquals(-1, days.notifyHour)
        assertEquals("", days.notifyAdvance)
        assertFalse(days.photoExpected)
        assertEquals(0f, days.photoAspect, 0f)

        val dated = ok(TaskTransfer.decode(TaskTransfer.encode(
            task("ONE_SHOT", targetDate = ms(PARIS, 2026, 11, 9)), emptyList(), "4.5.0", null, paris), paris))
        assertEquals("ONE_SHOT", dated.recurrenceType)
        assertEquals(ms(PARIS, 2026, 11, 9), dated.dueAt)

        val someday = ok(TaskTransfer.decode(TaskTransfer.encode(task("ONE_SHOT"), emptyList(), "4.5.0", null, paris), paris))
        assertEquals(0L, someday.dueAt)
    }

    @Test fun `l'echeance voyage en jour, pas en instant`() {
        val text = withTimeZone(PARIS) {
            TaskTransfer.encode(task("ONE_SHOT", targetDate = ms(PARIS, 2026, 11, 9)), emptyList(), "4.5.0", null, paris)
        }
        assertTrue(text.contains("\"2026-11-09\""))
        // Lu à Los Angeles : toujours le 9 novembre, à minuit LOCAL.
        val la = ok(TaskTransfer.decode(text, ZoneId.of(LOS_ANGELES)))
        assertEquals(ms(LOS_ANGELES, 2026, 11, 9), la.dueAt)
    }

    @Test fun `versions du format`() {
        val same = "MAINTASK:{\"f\":${TaskTransfer.FORMAT},\"a\":\"4.5.0\",\"t\":\"A\",\"c\":\"home\",\"r\":\"ONE_SHOT\"}"
        assertFalse(ok(TaskTransfer.decode(same, paris)).senderOutdated)
        val newer = "MAINTASK:{\"f\":${TaskTransfer.FORMAT + 1},\"a\":\"4.7.0\",\"t\":\"A\",\"zz\":3}"
        assertEquals(TaskTransfer.Result.TooNew("4.7.0"), TaskTransfer.decode(newer, paris))
        // Une future appli au format 2 lit un QR au format 1 : transfert, expéditeur à mettre à jour.
        assertTrue(ok(TaskTransfer.decode(same, paris, currentFormat = TaskTransfer.FORMAT + 1)).senderOutdated)
        val zero = "MAINTASK:{\"f\":0,\"t\":\"A\",\"r\":\"ONE_SHOT\"}"
        assertEquals(TaskTransfer.Result.Invalid, TaskTransfer.decode(zero, paris))   // aucun format 0
    }

    @Test fun `ce qui n'est pas un QR de tache PulseTask est refuse`() {
        listOf(
            null, "", "Bonjour", "https://exemple.org", "MAINTASK:pas du json", "MAINTASK:{}",
            "MAINTASK:{\"f\":1,\"t\":\"A\",\"r\":\"YEARLY\"}",           // récurrence inconnue
            "MAINTASK:{\"f\":1,\"t\":\"A\",\"r\":\"DAYS\",\"d\":0}"       // intervalle impossible
        ).forEach { assertEquals(it, TaskTransfer.Result.Invalid, TaskTransfer.decode(it, paris)) }
    }

    @Test fun `valeurs piegees bornees ou ignorees`() {
        val evil = "MAINTASK:{\"f\":1,\"t\":\"" + "x".repeat(500) + "\",\"r\":\"WEEKLY\",\"w\":-1," +
            "\"h\":99,\"v\":\"../../x\",\"due\":\"pas une date\",\"p\":1,\"pa\":999999,\"i\":[[\"\",1],[\"Ok\",1],\"oups\"]}"
        val d = ok(TaskTransfer.decode(evil, paris))
        assertEquals(200, d.title.length)
        assertEquals(0xFE, d.weekDays)          // bits des jours seulement
        assertEquals(-1, d.notifyHour)
        assertEquals("", d.notifyAdvance)
        assertEquals(0L, d.dueAt)
        assertEquals(listOf(DraftItem("Ok", true)), d.items)
        assertEquals(0f, d.photoAspect, 0f)     // forme de photo impossible : photo à reprendre à la main
    }

    @Test fun `la prochaine echeance de l'expediteur est retrouvee chez le receveur`() = withTimeZone(PARIS) {
        val cases = listOf(
            task("DAYS", intervalDays = 180),
            task("DAYS", intervalDays = 3),
            task("WEEKLY", weekDays = (1 shl Calendar.MONDAY) or (1 shl Calendar.THURSDAY)),
            task("WEEKLY"),
            task("MONTHLY", monthDays = 1 or (1 shl 15)),   // le 15 et le dernier jour
            task("MONTHLY")
        )
        // Échéances autour du changement d'heure du 25 octobre 2026 et d'une fin de mois.
        listOf(ms(PARIS, 2026, 10, 26), ms(PARIS, 2026, 10, 31), ms(PARIS, 2026, 11, 15), ms(PARIS, 2027, 3, 29))
            .forEach { firstDue ->
                cases.forEach { c ->
                    val ruleDue = c.copy(lastDoneAt = DateLogic.addCalendarDays(firstDue, -1)).nextDueAt
                    // Une échéance tombe toujours sur un jour de la règle : on part de celle-là.
                    val due = if (c.recurrenceType == "DAYS" || (c.weekDays == 0 && c.monthDays == 0)) firstDue else ruleDue
                    val last = TaskTransfer.lastDoneForFirstDue(c.recurrenceType, c.intervalDays, c.weekDays, c.monthDays, due)
                    assertEquals("$c / $due", due, c.copy(lastDoneAt = last).nextDueAt)
                }
            }
    }
}
