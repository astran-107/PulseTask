// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app

import com.pulsetask.app.backup.BackupManager
import com.pulsetask.app.data.*
import com.pulsetask.app.notification.ReminderPlan
import com.pulsetask.app.ui.timeLabel
import org.junit.Assert.*
import org.junit.Test

class TaskOptionsTest {
    private val due = ms(PARIS, 2026, 12, 18)
    private val task = Task(title = "Ticket", intervalDays = 1, lastDoneAt = 0, iconKey = "",
        recurrenceType = "ONE_SHOT", targetDate = due, notifyHour = 15, notifyAdvance = "1W,4D,9H,30M",
        options = TaskOptions(dueMinute = 20))
    private fun plan(t: Task, now: Long = ms(PARIS, 2026, 12, 1)) =
        ReminderPlan.remindersFor(t, 11, "J3", now).map { it.atMillis }

    @Test fun calendarMonthsFromAnniversary() = withTimeZone(PARIS) {
        val anchor = java.time.LocalDate.of(2026, 12, 15).toEpochDay()
        val early = EarlyOffset(2, 0, 0, Delivery.NOTIFICATION)
        val annual = task.copy(recurrenceType = "YEARLY", recurrenceStartDay = anchor, notifyHour = 11,
            options = TaskOptions(delivery = Delivery.ALARM), notifyAdvance = early.key)
        val thisYear = plan(annual, ms(PARIS, 2026, 10, 1))
        assertEquals(listOf(ms(PARIS, 2026, 12, 15, 11), ms(PARIS, 2026, 10, 15, 11)), thisYear)
        assertEquals(ms(PARIS, 2027, 10, 15, 11), plan(annual, thisYear.last()).last())
        assertEquals(ms(PARIS, 2027, 10, 15, 11), plan(annual, thisYear.first()).last())
        assertEquals(Delivery.NOTIFICATION, EarlyOffset.parse(annual.notifyAdvance).single().delivery)
    }

    @Test fun calendarMonthUsesLastDayAndRecoversOnLeapYear() = withTimeZone(PARIS) {
        val annual = task.copy(recurrenceType = "YEARLY", notifyHour = 11, options = TaskOptions(),
            recurrenceStartDay = java.time.LocalDate.of(2027, 3, 31).toEpochDay(),
            notifyAdvance = EarlyOffset(1, 0, 0).key)
        assertEquals(ms(PARIS, 2027, 2, 28, 11), plan(annual, ms(PARIS, 2027, 2, 1)).last())
        assertEquals(ms(PARIS, 2028, 2, 29, 11), plan(annual, ms(PARIS, 2027, 3, 1)).last())
    }

    @Test fun combinedAndLongLeadTimes() = withTimeZone(PARIS) {
        val a = EarlyOffset(0, 369, 36, Delivery.SILENT)
        val b = EarlyOffset(0, 46, 0, Delivery.ALARM)
        val c = EarlyOffset(0, 1, 15)
        val list = listOf(a, b, c)
        assertEquals(list, EarlyOffset.parse(EarlyOffset.encode(list)))
        assertEquals("369d 36min", a.compact)
        val single = task.copy(targetDate = ms(PARIS, 2027, 12, 15), notifyHour = 11, options = TaskOptions(),
            notifyAdvance = EarlyOffset.encode(list))
        assertEquals(listOf(ms(PARIS, 2027, 12, 15, 11), ms(PARIS, 2026, 12, 11, 10, 24),
            ms(PARIS, 2027, 10, 30, 11), ms(PARIS, 2027, 12, 14, 10, 45)), plan(single))
        assertFalse(a.fits(365))
        assertTrue(a.fits(400))
    }

    @Test fun preventsOverlappingCyclesAndDuplicates() = withTimeZone(PARIS) {
        val t = task.copy(recurrenceType = "DAYS", intervalDays = 3, notifyHour = 11, options = TaskOptions(),
            recurrenceStartDay = java.time.LocalDate.of(2026, 12, 15).toEpochDay(),
            notifyAdvance = "4D,6D,3D,500M,8H")
        assertEquals(listOf(ms(PARIS, 2026, 12, 15, 11), ms(PARIS, 2026, 12, 15, 2, 40),
            ms(PARIS, 2026, 12, 15, 3)), plan(t))
        val date = java.time.Instant.ofEpochMilli(due).atZone(java.time.ZoneId.of(PARIS))
        assertNotNull(earlyConflict(3, date, EarlyOffset.parse("1H,60M")))
        assertEquals(1, t.copy(recurrenceType = "WEEKLY", weekDays = 12).minimumGap())
        assertEquals(28, t.copy(recurrenceType = "MONTHLY", monthDays = 1).minimumGap())
    }

    @Test fun mixedOffsetsSurviveBackupAndShare() {
        val early = EarlyOffset(2, 3, 75, Delivery.NOTIFICATION)
        val t = task.copy(notifyAdvance = early.key)
        val backup = BackupManager.exportToJson(listOf(t), emptyList())
        assertEquals(early.key, BackupManager.importFromJson(backup).tasks.single().notifyAdvance)
        val shared = TaskTransfer.decode(TaskTransfer.encode(t, emptyList(), "test", null)) as TaskTransfer.Result.Ok
        assertEquals(early.key, shared.draft.notifyAdvance)
        assertTrue(EarlyOffset.parse("C0:0:0:SAME,C0:-1:3:ALARM,C2:0:0:INVALID").isEmpty())
    }

    @Test fun pickingDateAndClockProducesTheSameLocalTime() {
        val zone = java.time.ZoneId.of(PARIS)
        val due = java.time.ZonedDateTime.of(2027, 3, 28, 11, 0, 0, 0, zone)
        val chosen = java.time.ZonedDateTime.of(2027, 3, 27, 10, 45, 0, 0, zone)
        val lead = pickedOffset(due, chosen, Delivery.ALARM)!!
        assertEquals(EarlyOffset(0, 1, 15, Delivery.ALARM), lead)
        assertEquals(chosen, lead.before(due))
        assertNull(pickedOffset(due, due, null))
        assertNull(pickedOffset(due, due.plusMinutes(5), null))
        val evening = chosen.withHour(23)
        assertEquals(evening, pickedOffset(due, evening, null)!!.before(due))
    }

    @Test fun legacyAndMixedDurations() {
        assertEquals("1W,4D,9H,30M", EarlyOffset.encode(EarlyOffset.parse("1W,4D,9H,30M")))
        assertEquals("8 hours 20 minutes", EarlyOffset.parse("500M").single().label)
        assertEquals("2 months", EarlyOffset(2, 0, 0).label)
        assertEquals("1 day 15 minutes", EarlyOffset(0, 1, 15).label)
        assertFalse(EarlyOffset(0, 0, 4320).fits(3))
        assertTrue(EarlyOffset(0, 0, 4319).fits(3))
    }

    @Test fun mondayNightCanBeDayOneOrTheStartingInstant() {
        val zone = java.time.ZoneId.of("Europe/Copenhagen")
        val monday = java.time.LocalDateTime.of(2026, 12, 14, 22, 0)
        val ordinary = relativeDate(monday, 2, 0, 0, false, zone)!!
        val inclusive = relativeDate(monday, 2, 0, 0, true, zone)!!
        assertEquals(monday.plusDays(2), ordinary.toLocalDateTime())
        assertEquals(monday.plusDays(1), inclusive.toLocalDateTime())
        assertEquals(ordinary, relativeDate(monday, 0, 48, 0, false, zone))
        assertEquals(monday.plusMinutes(15), relativeDate(monday, 0, 0, 15, false, zone)?.toLocalDateTime())
        assertNull(relativeDate(monday, 0, 0, 0, false, zone))
        assertNull(relativeDate(monday, 1, 0, 60, false, zone))
    }

    @Test fun calendarDaysAndElapsedHoursDifferAtClockChanges() {
        val zone = java.time.ZoneId.of("Europe/Copenhagen")
        val start = java.time.LocalDateTime.of(2027, 3, 27, 22, 0)
        assertEquals(22, relativeDate(start, 2, 0, 0, false, zone)?.hour)
        assertEquals(23, relativeDate(start, 0, 48, 0, false, zone)?.hour)
        assertNull(relativeDate(start.withHour(2), 1, 0, 0, false, zone))
    }

    @Test fun calculatedOneOffHasOnlyOneAlarm() = withTimeZone(PARIS) {
        val start = java.time.LocalDateTime.of(2026, 12, 14, 22, 0)
        val zone = java.time.ZoneId.of(PARIS)
        val result = relativeDate(start, 2, 0, 0, true, zone)!!
        val alarm = task.copy(targetDate = result.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli(),
            notifyAdvance = "J0", notifyHour = result.hour, options = TaskOptions(delivery = Delivery.ALARM))
        assertEquals(listOf(ms(PARIS, 2026, 12, 15, 22)), plan(alarm))
        assertTrue(plan(alarm, result.toInstant().toEpochMilli()).isEmpty())
    }

    @Test fun lifecycle() {
        val done = task.copy(lastDoneAt = due)
        assertEquals(done, done.applyCompletionPolicy(Long.MAX_VALUE))
        val instant = done.copy(options = TaskOptions(0))
        assertEquals(due, instant.applyCompletionPolicy(due).archivedAt)
        val trash = done.copy(options = TaskOptions(6, trashOnCompletion = true))
        assertFalse(trash.applyCompletionPolicy(due + 6 * DAY_MS - 1).inTrash)
        assertTrue(trash.applyCompletionPolicy(due + 6 * DAY_MS).inTrash)
        assertFalse(instant.applyCompletionPolicy(due).inTrash)
        val delayed = done.copy(options = TaskOptions(10))
        val deadline = due + 10 * 86_400_000L
        assertEquals(delayed, delayed.applyCompletionPolicy(deadline - 1))
        val archived = delayed.applyCompletionPolicy(deadline + 1)
        assertEquals(deadline + 1, archived.archivedAt)
        assertEquals(archived, archived.applyCompletionPolicy(deadline + 30 * DAY_MS))
        assertEquals(0L, instant.copy(recurrenceType = "DAYS").applyCompletionPolicy(due).archivedAt)
    }

    @Test fun offsetsAndEdits() = withTimeZone(PARIS) {
        val expected = listOf(ms(PARIS, 2026, 12, 18, 15, 20), ms(PARIS, 2026, 12, 11, 15, 20),
            ms(PARIS, 2026, 12, 14, 15, 20), ms(PARIS, 2026, 12, 18, 6, 20), ms(PARIS, 2026, 12, 18, 14, 50))
        assertEquals(expected, plan(task))
        assertEquals(expected.map { it + 86_400_000 }, plan(task.copy(targetDate = due + 86_400_000)))
        assertEquals(expected.map { it - 60_000 }, plan(task.copy(options = TaskOptions(dueMinute = 19))))
        assertEquals(expected.dropLast(1), plan(task.copy(notifyAdvance = "1W,4D,9H,540M")))
        assertEquals(listOf(expected.first()), plan(task, expected.last()))
        assertTrue(plan(task, expected.first()).isEmpty())
    }

    @Test fun modesAndCompletion() = withTimeZone(PARIS) {
        Delivery.entries.forEach { mode ->
            val t = task.copy(options = TaskOptions(delivery = mode))
            assertEquals(mode == Delivery.NONE, plan(t).isEmpty())
            assertEquals(mode in listOf(Delivery.ALARM, Delivery.FULL_SCREEN), mode.rings)
            assertTrue(plan(t.copy(lastDoneAt = due)).isEmpty())
            assertTrue(plan(t.copy(isDisabled = true)).isEmpty())
        }
    }

    @Test fun anchoredOffsetsContinueAndRespectDst() = withTimeZone(PARIS) {
        val t = task.copy(recurrenceType = "DAYS", recurrenceStartDay = java.time.LocalDate.of(2027,3,28).toEpochDay(),
            notifyAdvance = "1D,24H", intervalDays = 3)
        val times = plan(t, ms(PARIS,2027,3,26))
        assertEquals(ms(PARIS,2027,3,27,15,20), times[1])
        assertEquals(ms(PARIS,2027,3,27,14,20), times[2])
        assertEquals(ms(PARIS,2027,3,31,15,20), plan(t, times.first()).first())
        withTimeZone(LOS_ANGELES) {
            assertEquals(ms(LOS_ANGELES,2027,3,28,15,20), plan(t).first())
        }
    }

    @Test fun fixedDateSurvivesTravel() = withTimeZone(LOS_ANGELES) {
        val travel = task.copy(dateZone = PARIS)
        assertEquals(ms(LOS_ANGELES, 2026, 12, 18, 15, 20), plan(travel).first())
        assertEquals(ms(LOS_ANGELES, 2026, 12, 18), TaskRules.formDueDate(travel))
        val snoozed = travel.copy(snoozedUntil = ms(PARIS, 2026, 12, 19))
        assertEquals(ms(LOS_ANGELES, 2026, 12, 19, 15, 20), plan(snoozed).first())
    }

    @Test fun clockFormats() {
        assertEquals("12:00 AM", timeLabel(0,0,false))
        assertEquals("12:00 PM", timeLabel(12,0,false))
        assertEquals("00:05", timeLabel(0,5,true))
        assertEquals("11:59 PM", timeLabel(23,59,false))
    }

    @Test fun backupAndPortableQr() {
        val custom = task.copy(archivedAt = due, lastDoneAt = due,
            options = TaskOptions(7, 45, Delivery.FULL_SCREEN, "content://media/1", true, 5, 15))
        val defaults = com.pulsetask.app.backup.BackupSettings("dark", 11, "J0", -1,
            alarmSound = "content://media/2", alarmVibrate = false, alarmMinutes = 3, alarmSnooze = 60)
        val json = BackupManager.exportToJson(listOf(custom), emptyList(), defaults)
        assertEquals(defaults, BackupManager.importFromJson(json).settings)
        assertEquals(custom, BackupManager.importFromJson(json).tasks.single())
        val qr = TaskTransfer.encode(custom, emptyList(), "test", null)
        val draft = (TaskTransfer.decode(qr) as TaskTransfer.Result.Ok).draft
        assertEquals(custom.options.copy(taskSound = null), draft.options)
        assertEquals(custom.notifyAdvance, draft.notifyAdvance)
        assertFalse(qr.contains("content:"))
        val legacy = TaskTransfer.decode("""MAINTASK:{"f":2,"t":"Old","r":"ONE_SHOT","h":0,"v":"J3"}""")
        assertEquals("J3", (legacy as TaskTransfer.Result.Ok).draft.notifyAdvance)
    }

    @Test fun trashBackupRoundTrip() {
        val deleted = task.copy(archivedAt = due, inTrash = true, recurrenceType = "DAYS",
            options = TaskOptions(6, trashOnCompletion = true))
        val defaults = com.pulsetask.app.backup.BackupSettings("dark", 11, "J0", -1, trashDays = 60)
        val restored = BackupManager.importFromJson(BackupManager.exportToJson(listOf(deleted), emptyList(), defaults))
        assertEquals(60, restored.settings?.trashDays)
        assertEquals(deleted, restored.tasks.single())
        assertFalse(ReminderPlan.hasReminders(deleted))
        assertEquals(-1, TaskOptions.read(deleted.options.json(portable = true), portable = true).archiveAfterDays)
    }

    @Test fun archiveMatching() {
        val row = ArchiveRow(1, "TICKET", "Café", due, listOf("Suitcase", "SUIT"))
        listOf("", " ", " Tick ", " CAFÉ", "suit").forEach { assertTrue(row.matches(it)) }
        assertFalse(row.matches("%"))
    }
}
