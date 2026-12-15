// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Carte QR code + photo : emplacement de la photo. */
class QrCardLayoutTest {

    private fun inside(box: QrCardLayout.Box, modules: Int) {
        val top = modules + QrCardLayout.GAP.toFloat()
        assertTrue(box.left >= 0f && box.left + box.width <= modules + 0.001f)
        assertTrue(box.top >= top - 0.001f && box.top + box.height <= top + modules * QrCardLayout.BOX_RATIO + 0.001f)
    }

    @Test fun `photo en paysage, toute la largeur, centree en hauteur`() {
        val box = QrCardLayout.photoBox(57, 2f)
        assertEquals(0f, box.left, 0.001f)
        assertEquals(57f, box.width, 0.001f)
        assertEquals(28.5f, box.height, 0.001f)
        assertEquals(57 + 4 + (57 * 0.75f - 28.5f) / 2, box.top, 0.001f)
        inside(box, 57)
    }

    @Test fun `photo en portrait, toute la hauteur, centree en largeur`() {
        val box = QrCardLayout.photoBox(57, 0.75f)
        assertEquals(57 * 0.75f, box.height, 0.001f)
        assertEquals(57 * 0.75f * 0.75f, box.width, 0.001f)
        assertEquals((57 - box.width) / 2, box.left, 0.001f)
        inside(box, 57)
    }

    @Test fun `la photo garde sa forme et reste dans son cadre, quelle que soit la taille du code`() {
        listOf(21, 57, 117).forEach { modules ->
            listOf(0.2f, 0.75f, 1f, 4f / 3f, 1.7f, 5f).forEach { aspect ->
                val box = QrCardLayout.photoBox(modules, aspect)
                assertEquals(aspect, box.width / box.height, 0.001f)
                inside(box, modules)
            }
        }
    }

    @Test fun `dimensions de la carte`() {
        assertEquals(65, QrCardLayout.cardWidth(57))
        assertEquals(65, QrCardLayout.cardHeight(57, withPhoto = false))
        assertEquals(4 + 57 + 4 + 43 + 4, QrCardLayout.cardHeight(57, withPhoto = true))
    }
}
