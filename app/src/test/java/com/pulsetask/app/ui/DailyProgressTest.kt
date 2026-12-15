// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Task
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyProgressTest {
    private val today = DateLogic.startOfDay(System.currentTimeMillis())
    private val due = Task(id = 1, title = "Today", intervalDays = 1, lastDoneAt = 0,
        iconKey = "", recurrenceType = "ONE_SHOT", targetDate = today)

    @Test
    fun completionReopenAndDeleteAreReflected() {
        assertEquals(DailyProgress(0, 1), dailyProgress(listOf(due), emptySet(), today))
        val completed = due.copy(lastDoneAt = today + 1)
        assertEquals(DailyProgress(1, 0), dailyProgress(listOf(completed), emptySet(), today))
        assertEquals(DailyProgress(0, 1), dailyProgress(listOf(completed.copy(lastDoneAt = 0)), emptySet(), today))
        assertEquals(0f, dailyProgress(emptyList(), setOf(due.id), today).fraction)
    }

    @Test
    fun completionHistoryDoesNotDoubleCountRecurringTasks() {
        val recurring = due.copy(id = 2, intervalDays = 2, recurrenceType = "DAYS")
        assertEquals(DailyProgress(1, 1), dailyProgress(listOf(due, recurring), setOf(recurring.id, 99), today))
        assertEquals(0.5f, dailyProgress(listOf(due, recurring), setOf(recurring.id), today).fraction)
    }
}
