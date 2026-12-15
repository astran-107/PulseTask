// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskRepositoryOrderTest {
    private fun task(id: Int, due: Long, paused: Boolean = false, done: Boolean = false) =
        Task(
            id = id,
            title = "Task",
            intervalDays = 0,
            lastDoneAt = if (done) due else 0,
            iconKey = "",
            isDisabled = paused,
            recurrenceType = "ONE_SHOT",
            targetDate = due
        )

    @Test
    fun priorityAndDueDateStayAheadOfPosition() {
        val tasks = listOf(task(1, 200), task(2, 0), task(3, 300, done = true), task(4, 100), task(5, 50, paused = true))
        assertEquals(listOf(4, 1, 2, 5, 3), tasks.sortedForTaskList(mapOf(1 to 0)).map(Task::id))
    }

    @Test
    fun equalDueDatesKeepInputOrderUnlessPreviousPositionsAreProvided() {
        val tasks = listOf(task(1, 100), task(2, 100), task(3, 100))
        assertEquals(listOf(1, 2, 3), tasks.sortedForTaskList().map(Task::id))
        assertEquals(listOf(3, 1, 2), tasks.sortedForTaskList(mapOf(3 to 0)).map(Task::id))
    }

    @Test fun sameDayUsesTaskTimeBeforePreviousPosition() {
        val morning = task(1, 100).copy(notifyHour = 8)
        val later = morning.copy(id = 2, options = morning.options.copy(dueMinute = 45))
        val evening = morning.copy(id = 3, notifyHour = 19)
        val tomorrow = morning.copy(id = 4, targetDate = 86_400_100, notifyHour = 5)
        val tasks = listOf(tomorrow, evening, later, morning)
        assertEquals(listOf(1, 2, 3, 4), tasks.sortedForTaskList(mapOf(3 to 0)).map(Task::id))
    }

    @Test fun changingEarlyReminderKeepsActiveSnoozeAndCompletionPolicy() {
        val original = task(1, 100).copy(notifyHour = 8, alarmSnoozedUntil = 900,
            snoozedUntil = 200, options = TaskOptions(delivery = Delivery.ALARM,
                archiveAfterDays = 6, trashOnCompletion = true))
        val edit = original.copy(notifyAdvance = "2D", options = TaskOptions(delivery = Delivery.ALARM))
        assertEquals(original.copy(notifyAdvance = "2D"), TaskRules.applyReminderEdit(original, edit))
        assertEquals(0L, TaskRules.applyReminderEdit(original, edit.copy(notifyHour = 9)).alarmSnoozedUntil)
        assertEquals(0L, TaskRules.applyReminderEdit(original,
            edit.copy(options = edit.options.copy(delivery = Delivery.NONE))).alarmSnoozedUntil)
    }
}
