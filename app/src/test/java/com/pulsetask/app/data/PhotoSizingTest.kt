// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoSizingTest {

    // ── Faut-il compresser ? ────────────────────────────────────────────────

    @Test fun `photo d'appareil 12 Mpx - a compresser`() {
        assertTrue(PhotoSizing.needsCompression(4000, 3000, 4_000_000))
    }

    @Test fun `petite image legere - gardee telle quelle`() {
        assertFalse(PhotoSizing.needsCompression(1080, 1920, 400_000))   // capture d'écran Full HD
        assertTrue(PhotoSizing.needsCompression(1080, 2400, 400_000))    // 2400 px > 2048 : réduite quand même
        assertFalse(PhotoSizing.needsCompression(2048, 1536, 900_000))   // pile à la limite
    }

    @Test fun `petite en pixels mais lourde - a compresser`() {
        assertTrue(PhotoSizing.needsCompression(2000, 1500, 3_000_000))
    }

    // ── Sous-échantillonnage au décodage ────────────────────────────────────

    @Test fun `sous-echantillonnage - jamais sous les trois quarts de la cible`() {
        assertEquals(2, PhotoSizing.sampleSize(4000, 3000))   // 12 Mpx → 2000 px
        assertEquals(4, PhotoSizing.sampleSize(8160, 6120))   // 50 Mpx → 2040 px (et pas 4080 en mémoire)
        assertEquals(1, PhotoSizing.sampleSize(3000, 2000))   // 3000/2 = 1500 < 1536 : décodé en entier
        assertEquals(1, PhotoSizing.sampleSize(1000, 800))
        listOf(3000 to 2000, 4000 to 3000, 8160 to 6120, 12000 to 9000, 3000 to 4000).forEach { (w, h) ->
            val s = PhotoSizing.sampleSize(w, h)
            assertTrue("trop réduit : $w×$h /$s", maxOf(w, h) / s >= PhotoSizing.MAX_SIDE * 3 / 4)
        }
    }

    // ── Dimensions finales ──────────────────────────────────────────────────

    @Test fun `reduction proportionnelle au grand cote`() {
        assertEquals(2048 to 1536, PhotoSizing.targetSize(4000, 3000))
        assertEquals(1536 to 2048, PhotoSizing.targetSize(3000, 4000))   // portrait
        assertEquals(2048 to 1152, PhotoSizing.targetSize(3840, 2160))
    }

    @Test fun `deja assez petite - inchangee`() {
        assertEquals(2000 to 1500, PhotoSizing.targetSize(2000, 1500))
        assertEquals(2048 to 2048, PhotoSizing.targetSize(2048, 2048))
    }

    @Test fun `panorama extreme - jamais zero pixel`() {
        val (w, h) = PhotoSizing.targetSize(20000, 5)
        assertEquals(2048, w)
        assertTrue(h >= 1)
    }

    // ── Photos orphelines ───────────────────────────────────────────────────

    private val day = 86_400_000L
    private val now = 100 * day

    @Test fun `seules les photos non referencees ET anciennes sont supprimees`() {
        val files = listOf(
            "utilisee.jpg" to now - 30 * day,     // référencée par une tâche
            "orpheline.jpg" to now - 3 * day,     // personne ne la référence, vieille de 3 jours
            "en-cours.jpg" to now - 60_000L,      // formulaire pas encore enregistré / appareil photo
        )
        assertEquals(listOf("orpheline.jpg"), PhotoSizing.orphans(files, setOf("utilisee.jpg"), now, day))
    }

    @Test fun `rien a supprimer`() {
        assertEquals(emptyList<String>(), PhotoSizing.orphans(emptyList(), emptySet(), now, day))
        assertEquals(emptyList<String>(),
            PhotoSizing.orphans(listOf("a.jpg" to 0L, "b.jpg" to 0L), setOf("a.jpg", "b.jpg"), now, day))
    }
}
