// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskRules

class AlarmSnoozeTest {
    private val now = 1_800_000_000_000L
    private val recurring = Task(id = 1, title = "Sample", intervalDays = 2,
        lastDoneAt = now - 86_400_000L, iconKey = "", notifyHour = 22,
        recurrenceStartDay = LocalDate.of(2026, 11, 29).toEpochDay())

    @Test
    fun defaultAndOneHourUseRelativeTime() {
        assertEquals(15, AlarmSnooze.DEFAULT_MINUTES)
        assertEquals(900, AlarmSnooze.customDuration(15, 0))
        assertEquals(now + 15 * 3_600_000L, AlarmSnooze.apply(recurring, 900, now)?.alarmSnoozedUntil)
        assertEquals(now + 900_000L, AlarmSnooze.apply(recurring, AlarmSnooze.DEFAULT_MINUTES, now)?.alarmSnoozedUntil)
        assertEquals(now + 3_600_000L, AlarmSnooze.apply(recurring, 60, now)?.alarmSnoozedUntil)
    }

    @Test
    fun snoozeKeepsOriginalRecurrenceAndPostponement() {
        val task = recurring.copy(snoozedUntil = now + 86_400_000L)
        val snoozed = checkNotNull(AlarmSnooze.apply(task, 60, now))
        assertEquals(task, snoozed.copy(alarmSnoozedUntil = 0L))
    }

    @Test
    fun duplicateActionAndInactiveTasksDoNotStartSnooze() {
        val snoozed = checkNotNull(AlarmSnooze.apply(recurring, 15, now))
        assertNull(AlarmSnooze.apply(snoozed, 60, now + 1_000L))
        assertNull(AlarmSnooze.apply(recurring.copy(isDisabled = true), 15, now))
        assertNull(AlarmSnooze.apply(recurring.copy(recurrenceType = "ONE_SHOT", targetDate = 0L), 15, now))
        assertEquals(15, AlarmSnooze.normalize(-1))
    }

    @Test
    fun customHoursAndMinutesRejectInvalidAndZeroDurations() {
        assertEquals(75, AlarmSnooze.customDuration(1, 15))
        assertEquals(59, AlarmSnooze.customDuration(0, 59))
        assertEquals(75, AlarmSnooze.normalize(75))
        assertNull(AlarmSnooze.customDuration(24, 1))
        assertNull(AlarmSnooze.customDuration(0, 60))
        assertNull(AlarmSnooze.customDuration(0, 0))
    }

    @Test
    fun editsPreserveOrClearSnoozeAccordingToSchedule() {
        val snoozed = checkNotNull(AlarmSnooze.apply(recurring, 15, now))
        assertEquals(snoozed.alarmSnoozedUntil,
            TaskRules.normalizeOnSave(snoozed, recurring.copy(title = "Renamed")).alarmSnoozedUntil)
        assertEquals(0L, TaskRules.normalizeOnSave(snoozed, recurring.copy(notifyHour = 21)).alarmSnoozedUntil)
        assertEquals(0L, TaskRules.normalizeOnSave(snoozed, recurring.copy(isDisabled = true)).alarmSnoozedUntil)
    }
}
