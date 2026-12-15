// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filtre « Aujourd'hui » / tuile (TaskRules.isDueToday). Mercredi 14 octobre 2026, 10h, Paris. */
class TaskDueTodayTest {

    private val now = ms(PARIS, 2026, 10, 14, 10)

    private fun everyDays(n: Int, lastDoneAt: Long, snoozedUntil: Long = 0L, disabled: Boolean = false) = Task(
        title = "t", intervalDays = n, lastDoneAt = lastDoneAt, iconKey = "home",
        recurrenceType = "DAYS", snoozedUntil = snoozedUntil, isDisabled = disabled
    )

    private fun oneShot(targetDate: Long, lastDoneAt: Long = 0L) = Task(
        title = "t", intervalDays = 0, lastDoneAt = lastDoneAt, iconKey = "home",
        recurrenceType = "ONE_SHOT", targetDate = targetDate
    )

    @Test fun `en retard - oui`() = withTimeZone(PARIS) {
        assertTrue(TaskRules.isDueToday(everyDays(7, ms(PARIS, 2026, 10, 1, 9)), now))   // dû le 8
    }

    @Test fun `due aujourd'hui, meme a une heure deja passee ou a venir - oui`() = withTimeZone(PARIS) {
        assertTrue(TaskRules.isDueToday(everyDays(7, ms(PARIS, 2026, 10, 7, 23)), now))  // dû le 14 à 23h
        assertTrue(TaskRules.isDueToday(oneShot(ms(PARIS, 2026, 10, 14)), now))
    }

    @Test fun `demain - non`() = withTimeZone(PARIS) {
        assertFalse(TaskRules.isDueToday(oneShot(ms(PARIS, 2026, 10, 15)), now))
        assertFalse(TaskRules.isDueToday(everyDays(7, ms(PARIS, 2026, 10, 8, 0, 30)), now))  // dû le 15 à 0h30
    }

    @Test fun `en pause, terminee ou Un jour - non`() = withTimeZone(PARIS) {
        assertFalse(TaskRules.isDueToday(everyDays(7, ms(PARIS, 2026, 10, 1), disabled = true), now))
        assertFalse(TaskRules.isDueToday(oneShot(ms(PARIS, 2026, 10, 12), lastDoneAt = ms(PARIS, 2026, 10, 12, 18)), now))
        assertFalse(TaskRules.isDueToday(oneShot(targetDate = 0L), now))
    }

    @Test fun `reportee a plus tard - non, reportee a aujourd'hui - oui`() = withTimeZone(PARIS) {
        val due8 = ms(PARIS, 2026, 10, 1, 9)   // dû le 8 (en retard)
        assertFalse(TaskRules.isDueToday(everyDays(7, due8, snoozedUntil = ms(PARIS, 2026, 10, 16)), now))
        assertTrue(TaskRules.isDueToday(everyDays(7, due8, snoozedUntil = ms(PARIS, 2026, 10, 14)), now))
    }
}
