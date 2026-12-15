// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import com.pulsetask.app.LOS_ANGELES
import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Passages à l'heure d'été/d'hiver : Paris 29 mars 2026 (23 h) et 25 octobre 2026 (25 h) ;
 *  Los Angeles 8 mars 2026 et 1er novembre 2026. */
class DateLogicTest {

    private fun zdt(zone: String, millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.of(zone))
    private val paris = ZoneId.of(PARIS)

    // ── Jours entre deux dates ──────────────────────────────────────────────

    @Test fun `jours entre deux dates a travers le passage a l'heure d'ete`() {
        // L'ancienne formule (différence de minuits / 24 h) donnait 2 puis 6 : un jour de moins.
        assertEquals(3, DateLogic.calendarDaysBetween(ms(PARIS, 2026, 3, 28, 10), ms(PARIS, 2026, 3, 31, 0), paris))
        assertEquals(7, DateLogic.calendarDaysBetween(ms(PARIS, 2026, 3, 25, 12), ms(PARIS, 2026, 4, 1, 0), paris))
    }

    @Test fun `jours entre deux dates a travers le passage a l'heure d'hiver`() {
        assertEquals(8, DateLogic.calendarDaysBetween(ms(PARIS, 2026, 10, 20, 9), ms(PARIS, 2026, 10, 28, 9), paris))
        assertEquals(1, DateLogic.calendarDaysBetween(ms(PARIS, 2026, 10, 24, 23), ms(PARIS, 2026, 10, 25, 0, 30), paris))
    }

    @Test fun `jours entre deux dates a Los Angeles`() {
        val la = ZoneId.of(LOS_ANGELES)
        assertEquals(3, DateLogic.calendarDaysBetween(ms(LOS_ANGELES, 2026, 3, 7, 12), ms(LOS_ANGELES, 2026, 3, 10, 0), la))
        assertEquals(4, DateLogic.calendarDaysBetween(ms(LOS_ANGELES, 2026, 10, 29, 12), ms(LOS_ANGELES, 2026, 11, 2, 8), la))
    }

    @Test fun `meme jour = 0 et passe = negatif`() {
        assertEquals(0, DateLogic.calendarDaysBetween(ms(PARIS, 2026, 5, 4, 0, 5), ms(PARIS, 2026, 5, 4, 23, 55), paris))
        assertEquals(-3, DateLogic.calendarDaysBetween(ms(PARIS, 2026, 3, 31, 9), ms(PARIS, 2026, 3, 28, 9), paris))
    }

    // ── Ajout de jours calendaires ──────────────────────────────────────────

    @Test fun `ajouter un jour conserve l'heure locale meme le jour du changement d'heure`() {
        val result = zdt(PARIS, DateLogic.addCalendarDays(ms(PARIS, 2026, 3, 28, 23, 30), 1, paris))
        assertEquals(LocalDateTime.of(2026, 3, 29, 23, 30), result.toLocalDateTime())
        // L'ancienne addition de 24 h aurait donné le 30 mars 00:30 : le mauvais jour.
    }

    @Test fun `ajouter 30 jours a travers l'heure d'ete conserve l'heure`() {
        val result = zdt(PARIS, DateLogic.addCalendarDays(ms(PARIS, 2026, 3, 15, 10), 30, paris))
        assertEquals(LocalDateTime.of(2026, 4, 14, 10, 0), result.toLocalDateTime())
    }

    @Test fun `soustraire des jours (avance de rappel) tombe sur le bon jour`() {
        // Échéance le 31 mars à minuit, avance de 3 jours : le 28 mars (l'ancienne méthode donnait le 27 à 23h).
        val result = zdt(PARIS, DateLogic.addCalendarDays(ms(PARIS, 2026, 3, 31, 0), -3, paris))
        assertEquals(LocalDateTime.of(2026, 3, 28, 0, 0), result.toLocalDateTime())
    }

    @Test fun `debut de journee`() {
        val start = DateLogic.startOfDay(ms(PARIS, 2026, 3, 29, 15), paris)
        assertEquals(LocalDateTime.of(2026, 3, 29, 0, 0), zdt(PARIS, start).toLocalDateTime())
    }

    // ── Délai avant un rappel ───────────────────────────────────────────────

    @Test fun `delai jusqu'a l'heure du rappel le jour du passage a l'heure d'hiver`() {
        // 24 oct 20:00 (UTC+2) → 25 oct 09:00 (UTC+1) : 14 h réelles
        val delay = DateLogic.delayUntilHour(ms(PARIS, 2026, 10, 25, 0), 9, ms(PARIS, 2026, 10, 24, 20), paris)
        assertEquals(14L * 3_600_000L, delay)
    }

    @Test fun `delai jusqu'a l'heure du rappel le jour du passage a l'heure d'ete`() {
        // 28 mars 20:00 (UTC+1) → 29 mars 09:00 (UTC+2) : 12 h réelles
        val delay = DateLogic.delayUntilHour(ms(PARIS, 2026, 3, 29, 0), 9, ms(PARIS, 2026, 3, 28, 20), paris)
        assertEquals(12L * 3_600_000L, delay)
    }

    @Test fun `delai negatif quand l'heure est deja passee`() {
        val delay = DateLogic.delayUntilHour(ms(PARIS, 2026, 5, 4, 0), 9, ms(PARIS, 2026, 5, 4, 10), paris)
        assertEquals(-3_600_000L, delay)
    }

    // ── DatePicker Material 3 (UTC) ↔ jour local ────────────────────────────

    private val zones = listOf(PARIS, LOS_ANGELES, "Pacific/Auckland", "Pacific/Kiritimati", "Pacific/Pago_Pago")

    @Test fun `le jour choisi dans le DatePicker reste le meme jour en local, dans tous les fuseaux`() {
        val utcMidnight = LocalDate.of(2026, 10, 19).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        zones.forEach { zone ->
            val local = DateLogic.localMidnightFromUtcDatePicker(utcMidnight, ZoneId.of(zone))
            assertEquals("fuseau $zone", LocalDateTime.of(2026, 10, 19, 0, 0), zdt(zone, local).toLocalDateTime())
        }
    }

    @Test fun `ouverture du DatePicker sur le bon jour en France - avant elle tombait sur la veille`() {
        val parisMidnight = ms(PARIS, 2026, 10, 19, 0)   // = 18 octobre 22:00 UTC
        val forPicker = DateLogic.utcPickerMillisForLocalDay(parisMidnight, paris)
        val expected = LocalDate.of(2026, 10, 19).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        assertEquals(expected, forPicker)
    }

    @Test fun `aller-retour local - UTC du DatePicker - local pour tous les jours de l'annee`() {
        zones.forEach { zone ->
            val z = ZoneId.of(zone)
            var day = LocalDate.of(2026, 1, 1)
            repeat(400) {
                val start = day.atStartOfDay(z).toInstant().toEpochMilli()
                val evening = day.atTime(21, 45).atZone(z).toInstant().toEpochMilli()
                val back = DateLogic.localMidnightFromUtcDatePicker(DateLogic.utcPickerMillisForLocalDay(evening, z), z)
                assertEquals("$zone $day", start, back)
                day = day.plusDays(1)
            }
        }
    }
}
