// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import com.pulsetask.app.PARIS
import com.pulsetask.app.data.AnchoredRecurrence
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AnchoredReminderTest {
    private val anchor = LocalDate.of(2026, 11, 29)
    private val task = Task(title = "Task", intervalDays = 2, lastDoneAt = 0, iconKey = "",
        recurrenceStartDay = anchor.toEpochDay(), notifyHour = 22)

    @Test
    fun anchoredReminderContinuesWithoutCompletionAcrossMonthsAndYears() = withTimeZone(PARIS) {
        for ((now, next) in listOf(
            ms(PARIS, 2026, 11, 29, 21) to ms(PARIS, 2026, 11, 29, 22),
            ms(PARIS, 2026, 11, 29, 22) to ms(PARIS, 2026, 12, 1, 22),
            ms(PARIS, 2026, 12, 4) to ms(PARIS, 2026, 12, 5, 22),
            ms(PARIS, 2026, 12, 31, 22) to ms(PARIS, 2027, 1, 2, 22)
        )) {
            assertEquals(next, ReminderPlan.remindersFor(task, 11, "J0", now).single().atMillis)
        }
    }

    @Test
    fun completionAndSnoozeKeepAnchorParity() = withTimeZone(PARIS) {
        val now = ms(PARIS, 2026, 12, 4, 9)
        assertEquals(ms(PARIS, 2026, 12, 5, 22),
            ReminderPlan.remindersFor(task.copy(lastDoneAt = now), 11, "J0", now).single().atMillis)
        val delayed = task.copy(snoozedUntil = ms(PARIS, 2026, 12, 6))
        assertEquals(ms(PARIS, 2026, 12, 6, 22), ReminderPlan.remindersFor(delayed, 11, "J1", now).single().atMillis)
        val afterSnooze = ReminderPlan.remindersFor(delayed, 11, "J0", ms(PARIS, 2026, 12, 6, 22))
        assertEquals(ms(PARIS, 2026, 12, 7, 22), afterSnooze.single().atMillis)
    }

    @Test
    fun daytimeReminderKeepsItsWallTimeAcrossDst() = withTimeZone(PARIS) {
        val spring = task.copy(recurrenceStartDay = LocalDate.of(2027, 3, 27).toEpochDay())
        val before = ms(PARIS, 2027, 3, 27, 22)
        val result = ReminderPlan.remindersFor(spring, 11, "J0", before).single().atMillis
        assertEquals(ms(PARIS, 2027, 3, 29, 22), result)
        assertEquals(47L * 3_600_000, result - before)
    }

    @Test
    fun matchingAdvanceAndDueProduceOneReminder() = withTimeZone(PARIS) {
        val daily = task.copy(intervalDays = 1)
        val reminders = ReminderPlan.remindersFor(daily, 11, "J1", ms(PARIS, 2026, 12, 2))
        assertEquals(Reminder.Kind.DUE, reminders.single().kind)
    }

    @Test
    fun calendarRulesAndLeapDayKeepOriginalAnchor() {
        val zone = ZoneId.of(PARIS)
        val leap = LocalDate.of(2024, 2, 29)
        val annual = task.copy(recurrenceType = "YEARLY", recurrenceStartDay = leap.toEpochDay())
        assertEquals(LocalDate.of(2027, 2, 28), AnchoredRecurrence.nextDate(annual, LocalDate.of(2027, 1, 1), zone))
        assertEquals(LocalDate.of(2028, 2, 29), AnchoredRecurrence.nextDate(annual, LocalDate.of(2028, 1, 1), zone))
        val monday = task.copy(recurrenceType = "WEEKLY", weekDays = 1 shl 2)
        assertEquals(LocalDate.of(2026, 11, 30), AnchoredRecurrence.nextDate(monday, anchor, zone))
        val lastOfMonth = task.copy(recurrenceType = "MONTHLY", monthDays = 1)
        assertEquals(leap, AnchoredRecurrence.nextDate(lastOfMonth.copy(recurrenceStartDay = LocalDate.of(2024, 1, 1).toEpochDay()),
            LocalDate.of(2024, 2, 1), zone))
        assertNull(AnchoredRecurrence.readStartDay(Long.MIN_VALUE))
    }

    @Test
    fun backupAndQrPreserveTheCalendarAnchor() {
        val json = com.pulsetask.app.backup.BackupManager.exportToJson(listOf(task), emptyList())
        val saved = com.pulsetask.app.backup.BackupManager.importFromJson(json).tasks.single()
        assertEquals(task.recurrenceStartDay, saved.recurrenceStartDay)
        val code = com.pulsetask.app.data.TaskTransfer.encode(task, emptyList(), "4.6.0-dev", null)
        val decoded = com.pulsetask.app.data.TaskTransfer.decode(code) as com.pulsetask.app.data.TaskTransfer.Result.Ok
        assertEquals(task.recurrenceStartDay, decoded.draft.recurrenceStartDay)
        assertEquals(22, decoded.draft.notifyHour)
    }

    @Test
    fun editingAnchorClearsSnoozeAndKeepsHistory() {
        val original = task.copy(lastDoneAt = 100L, snoozedUntil = 500L)
        val changed = TaskRules.normalizeOnSave(original, original.copy(recurrenceStartDay = null))
        assertEquals(0L, changed.snoozedUntil)
        assertEquals(100L, changed.lastDoneAt)
    }
}
