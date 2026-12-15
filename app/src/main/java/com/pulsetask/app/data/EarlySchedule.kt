// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Shortest gap between adjacent occurrences. The month sample covers all
 * month lengths and both February transitions, including last-day rules. */
fun Task.minimumGap(): Int? = when (recurrenceType) {
    "ONE_SHOT" -> null
    "YEARLY" -> 365
    "WEEKLY" -> {
        val days = (1..7).filter { weekDays and (1 shl it) != 0 }
        if (days.isEmpty()) 7 else (days + (days.first() + 7)).zipWithNext { a, b -> b - a }.min()
    }
    "MONTHLY" -> monthlyGap(monthDays)
    else -> intervalDays.coerceAtLeast(1)
}

// Includes every adjacent pair of month lengths, including leap February.
// Consecutive 31-day months also cover masks that skip shorter months.
private val monthLengths = intArrayOf(31, 28, 31, 29, 31, 30, 31, 31)

private fun monthlyGap(mask: Int): Int {
    if (mask == 0) return 30
    var best = 31
    var last = -31
    var base = 0
    for (length in monthLengths) {
        var selected = mask and (-1 ushr (31 - length)) and -2
        if (mask and 1 != 0) selected = selected or (1 shl length)
        while (selected != 0) {
            val day = base + selected.countTrailingZeroBits()
            best = minOf(best, day - last)
            if (best == 1) return 1
            last = day
            selected = selected and (selected - 1)
        }
        base += length
    }
    return best
}

fun EarlyOffset.fits(gap: Int?): Boolean {
    if (gap == null) return true
    // Maximum number of calendar days covered by the month component.
    // Ordinary and leap years are both included.
    val maxDays = if (months == 0) 0L else {
        if (months.toLong() * 28 >= gap) return false
        val years = months / 12
        val extra = months % 12
        val longest = (1..12).maxOf {
            val start = LocalDate.of(2024, it, 1)
            ChronoUnit.DAYS.between(start, start.plusMonths(extra.toLong()))
        }
        years * 366L + longest
    }
    return (maxDays + days) * 1440L + minutes < gap * 1440L
}

fun earlyConflict(gap: Int?, due: ZonedDateTime?, items: List<EarlyOffset>): String? {
    if (items.any { !it.fits(gap) }) {
        return "Choose a lead time shorter than the repeat interval ($gap " +
            (if (gap == 1) "day" else "days") + ")."
    }
    if (due != null && items.map { it.before(due).toInstant() }.distinct().size < items.size)
        return "Two reminders fall at the same time. Change or remove one."
    return null
}


/** Convert a picked instant to calendar days followed by elapsed minutes.
 * This preserves local clock time when a DST switch occurs between the dates. */
fun pickedOffset(due: ZonedDateTime, chosen: ZonedDateTime, delivery: Delivery?): EarlyOffset? {
    if (!chosen.isBefore(due)) return null
    val local = chosen.withZoneSameInstant(due.zone)
    var count = ChronoUnit.DAYS.between(local.toLocalDate(), due.toLocalDate())
    if (due.minusDays(count).isBefore(local)) count--
    val rest = ChronoUnit.MINUTES.between(local, due.minusDays(count))
    if (count < 0 || rest < 0 || count + rest == 0L) return null
    return EarlyOffset(0, count.toInt(), rest, delivery)
}
