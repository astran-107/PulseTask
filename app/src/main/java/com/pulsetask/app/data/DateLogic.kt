// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * Arithmétique de dates de l'appli — pur Java/Kotlin (aucune dépendance Android), donc testable en
 * JUnit dans n'importe quel fuseau.
 *
 * Règle : une durée « en jours » est une durée en **jours calendaires locaux**, jamais en blocs de
 * 24 h (86 400 000 ms). Un jour local dure 23 h ou 25 h lors du passage à l'heure d'été/d'hiver :
 * additionner des multiples de 24 h fait tomber une échéance sur le mauvais jour, et diviser une
 * différence de minuits par 24 h donne « un jour de moins » pour toute échéance située après le
 * changement d'heure.
 *
 * Le fuseau est lu à chaque appel ([ZoneId.systemDefault]) : il suit un changement de fuseau du
 * téléphone, et `TimeZone.setDefault` dans les tests.
 */
object DateLogic {

    private fun zone(): ZoneId = ZoneId.systemDefault()

    fun localDate(millis: Long, zone: ZoneId = zone()): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** Nombre de jours calendaires entre le jour de [fromMillis] et celui de [toMillis]
     *  (négatif si [toMillis] est avant). Indépendant de l'heure de la journée et des changements d'heure. */
    fun calendarDaysBetween(fromMillis: Long, toMillis: Long, zone: ZoneId = zone()): Int =
        ChronoUnit.DAYS.between(localDate(fromMillis, zone), localDate(toMillis, zone)).toInt()

    /** [millis] + [days] jours calendaires, en conservant l'heure locale (négatif accepté). */
    fun addCalendarDays(millis: Long, days: Int, zone: ZoneId = zone()): Long =
        Instant.ofEpochMilli(millis).atZone(zone).plusDays(days.toLong()).toInstant().toEpochMilli()

    /** Minuit local du jour de [millis]. */
    fun startOfDay(millis: Long, zone: ZoneId = zone()): Long =
        localDate(millis, zone).atStartOfDay(zone).toInstant().toEpochMilli()

    /** L'instant où il sera [hour]h00 locale le jour de [dayMillis] (heure d'une alarme de rappel). */
    fun atHour(dayMillis: Long, hour: Int, zone: ZoneId = zone()): Long =
        localDate(dayMillis, zone).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    /** L'instant où il sera [hour]h00 locale le jour de [targetDayMillis], moins [nowMillis] : délai
     *  avant un rappel. Négatif si cette heure est déjà passée. */
    fun delayUntilHour(targetDayMillis: Long, hour: Int, nowMillis: Long, zone: ZoneId = zone()): Long =
        atHour(targetDayMillis, hour, zone) - nowMillis

    /** Le `DatePicker` Material 3 renvoie **minuit UTC** du jour choisi : on retrouve le même jour
     *  calendaire (année/mois/jour lus en UTC) et on renvoie son **minuit local** (issue #11). */
    fun localMidnightFromUtcDatePicker(utcMillis: Long, zone: ZoneId = zone()): Long =
        Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()

    /** Sens inverse, pour initialiser le `DatePicker` (qui attend du **UTC**) : le jour calendaire
     *  LOCAL de [localMillis] devient le minuit UTC de ce même jour. Passer un minuit local tel
     *  quel ouvrait le sélecteur sur la veille en UTC+ (France). */
    fun utcPickerMillisForLocalDay(localMillis: Long, zone: ZoneId = zone()): Long =
        localDate(localMillis, zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}
