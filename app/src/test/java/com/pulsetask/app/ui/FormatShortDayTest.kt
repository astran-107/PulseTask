// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import com.pulsetask.app.PARIS
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Date courte (« Prochaine : … », « Tâche ajoutée · … ») : l'année seulement hors année en cours. */
class FormatShortDayTest {

    private val now = ms(PARIS, 2026, 10, 14, 10)

    // Hors appareil, pas de motif adapté à la langue : on garde le squelette tel quel.
    private val skeletonAsIs: (Locale, String) -> String = { _, skeleton -> skeleton }

    @Test fun `meme annee - pas d'annee`() = withTimeZone(PARIS) {
        val s = formatShortDay(ms(PARIS, 2026, 12, 31, 12), Locale.FRENCH, now, skeletonAsIs)
        assertFalse(s, s.contains("2026"))
    }

    @Test fun `annee suivante - annee affichee`() = withTimeZone(PARIS) {
        val s = formatShortDay(ms(PARIS, 2027, 9, 26), Locale.FRENCH, now, skeletonAsIs)
        assertTrue(s, s.contains("2027"))
        val en = formatShortDay(ms(PARIS, 2027, 1, 2), Locale.ENGLISH, now, skeletonAsIs)
        assertTrue(en, en.contains("2027"))
    }
}
