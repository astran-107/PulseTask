// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Calendar days keep local clock time. Hours and minutes are elapsed time.
 * A one-off task stores a local date and minute, so reject impossible wall
 * times and the unrepresentable second occurrence of a repeated hour. */
internal fun relativeDate(
    start: LocalDateTime, days: Int, hours: Int, minutes: Int, includeFirst: Boolean, zone: ZoneId
): ZonedDateTime? {
    if (days !in 0..99999 || hours !in 0..99999 || minutes !in 0..59) return null
    if (includeFirst && days == 0) return null
    if (days == 0 && hours == 0 && minutes == 0) return null
    if (zone.rules.getValidOffsets(start).isEmpty()) return null
    val day = start.plusDays(days.toLong() - if (includeFirst) 1L else 0L)
    if (zone.rules.getValidOffsets(day).isEmpty()) return null
    val result = day.atZone(zone).plusHours(hours.toLong()).plusMinutes(minutes.toLong())
    if (result.year !in 1900..2100 || result.toLocalDateTime().atZone(zone) != result) return null
    return result
}

