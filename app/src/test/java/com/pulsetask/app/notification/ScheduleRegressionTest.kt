// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import com.pulsetask.app.data.Task
import com.pulsetask.app.data.minimumGap
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleRegressionTest {
    private val zone = ZoneId.of("Europe/Copenhagen")
    private fun at(date: String, hour: Int) =
        LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun digestKeepsThirtyFullDaysAcrossSpringClockChange() {
        val last = at("2026-03-01", 11)
        assertEquals(at("2026-04-01", 11), nextDigestAt(last, last, zone))
    }

    @Test fun overdueDigestUsesNextMorning() {
        assertEquals(at("2026-06-02", 11), nextDigestAt(0, at("2026-06-01", 14), zone))
        assertEquals(at("2026-06-01", 11), nextDigestAt(0, at("2026-06-01", 9), zone))
    }

    @Test fun monthlyGapMatchesCalendarIncludingLeapDayAndLastDayAliases() {
        val task = Task(title = "Test", intervalDays = 1, lastDoneAt = 0, iconKey = "",
            recurrenceType = "MONTHLY")
        val start = LocalDate.of(2023, 1, 1)
        val dates = (0L..760L).map { start.plusDays(it) }
        for (a in 0..31) for (b in a..31) {
            val mask = (1 shl a) or (1 shl b)
            val actual = dates.filter {
                it.dayOfMonth == a || it.dayOfMonth == b ||
                    (a == 0 && it.dayOfMonth == it.lengthOfMonth())
            }
            val gap = actual.zipWithNext { x, y -> (y.toEpochDay() - x.toEpochDay()).toInt() }.min()
            assertEquals(gap, task.copy(monthDays = mask).minimumGap())
        }
    }

    @Test fun overdueReminderDoesNotInterruptSnooze() {
        val now = at("2026-06-02", 11)
        val late = Task(title = "Test", intervalDays = 1, lastDoneAt = 0, iconKey = "",
            recurrenceType = "ONE_SHOT", targetDate = at("2026-05-30", 11))
        val snoozed = late.copy(id = 2, alarmSnoozedUntil = now + 60_000L)
        assertEquals(listOf(late), ReminderPlan.overdueToRemind(listOf(late, snoozed), now, 1))
    }
}
