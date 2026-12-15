// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object AnchoredRecurrence {
    fun readStartDay(day: Long): Long? =
        day.takeIf { it in LocalDate.of(1, 1, 1).toEpochDay()..LocalDate.of(9999, 12, 31).toEpochDay() }

    fun dueDate(task: Task, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val day = nextDate(task, DateLogic.localDate(now, zone), zone) ?: return null
        return day.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun nextDate(task: Task, onOrAfter: LocalDate, zone: ZoneId): LocalDate? {
        if (task.recurrenceType == "ONE_SHOT") return null
        val anchor = LocalDate.ofEpochDay(readStartDay(task.recurrenceStartDay ?: return null) ?: return null)
        val afterCompletion = if (task.lastDoneAt > 0L) DateLogic.localDate(task.lastDoneAt, zone).plusDays(1) else anchor
        val first = maxOf(anchor, onOrAfter, afterCompletion)
        return when {
            task.recurrenceType == "WEEKLY" && task.weekDays and 0xFE != 0 ->
                (0L..6L).asSequence().map(first::plusDays)
                    .first { (task.weekDays shr (it.dayOfWeek.value % 7 + 1)) and 1 == 1 }
            task.recurrenceType == "MONTHLY" && task.monthDays != 0 ->
                (0L..61L).asSequence().map(first::plusDays).first { day ->
                    ((task.monthDays ushr day.dayOfMonth) and 1 == 1) ||
                        (task.monthDays and 1 == 1 && day.dayOfMonth == day.lengthOfMonth())
                }
            task.recurrenceType == "YEARLY" -> {
                val thisYear = anchor.withYear(first.year)
                if (thisYear >= first) thisYear else anchor.withYear(first.year + 1)
            }
            else -> {
                val interval = when (task.recurrenceType) {
                    "WEEKLY" -> 7L
                    "MONTHLY" -> 30L
                    else -> task.intervalDays.toLong().coerceAtLeast(1)
                }
                val elapsed = ChronoUnit.DAYS.between(anchor, first)
                anchor.plusDays(((elapsed + interval - 1) / interval) * interval)
            }
        }
    }
}
