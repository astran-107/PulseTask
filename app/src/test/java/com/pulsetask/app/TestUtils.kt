// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

const val PARIS = "Europe/Paris"
const val LOS_ANGELES = "America/Los_Angeles"

/** Instant (ms) de la date/heure locale donnée dans le fuseau [zone]. */
fun ms(zone: String, year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
    ZonedDateTime.of(year, month, day, hour, minute, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli()

/** Exécute [block] avec [zoneId] comme fuseau par défaut de la JVM (restauré ensuite) : le code
 *  de l'appli lit le fuseau du système à chaque appel. */
inline fun <T> withTimeZone(zoneId: String, block: () -> T): T {
    val previous = TimeZone.getDefault()
    TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
    try {
        return block()
    } finally {
        TimeZone.setDefault(previous)
    }
}
