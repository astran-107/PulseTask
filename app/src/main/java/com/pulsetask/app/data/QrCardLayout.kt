// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import kotlin.math.ceil

/**
 * Carte de transfert d'une tâche : le QR code, et la photo de la tâche juste en dessous, sur la
 * même image. Une seule prise de vue suffit : le receveur lit le QR code et s'en sert de repère
 * pour découper la photo (position et forme connues, la forme voyageant dans le QR code).
 *
 * Mesures en CASES du QR code (une case = un petit carré), origine au coin haut gauche du QR code
 * (zone blanche de silence exclue) : la géométrie ne dépend ni de la taille d'affichage, ni de
 * l'angle de la photo prise par le receveur. Règles pures, testées en JUnit.
 */
object QrCardLayout {
    /** Marge blanche autour de la carte (zone de silence du QR code). */
    const val MARGIN = 4
    /** Espace entre le QR code et la photo (aussi une zone de silence). */
    const val GAP = 4
    /** Cadre de la photo : toute la largeur du QR code, 3/4 de sa hauteur. */
    const val BOX_RATIO = 0.75f

    data class Box(val left: Float, val top: Float, val width: Float, val height: Float)

    /** Emplacement de la photo de rapport largeur / hauteur [aspect], entière et centrée dans son cadre. */
    fun photoBox(modules: Int, aspect: Float): Box {
        val boxWidth = modules.toFloat()
        val boxHeight = modules * BOX_RATIO
        val top = modules + GAP.toFloat()
        return if (aspect >= boxWidth / boxHeight) {
            val height = boxWidth / aspect
            Box(0f, top + (boxHeight - height) / 2, boxWidth, height)
        } else {
            val width = boxHeight * aspect
            Box((boxWidth - width) / 2, top, width, boxHeight)
        }
    }

    fun cardWidth(modules: Int): Int = modules + 2 * MARGIN

    fun cardHeight(modules: Int, withPhoto: Boolean): Int =
        if (withPhoto) MARGIN + modules + GAP + ceil(modules * BOX_RATIO).toInt() + MARGIN
        else modules + 2 * MARGIN

    /**
     * Centres des motifs de repérage que la lecture du QR code retrouve dans l'image, dans l'ordre
     * de zxing : bas gauche, haut gauche, haut droit, puis motif d'alignement (version 2 et plus).
     */
    fun referenceCenters(modules: Int): List<Pair<Float, Float>> = listOf(
        3.5f to modules - 3.5f,
        3.5f to 3.5f,
        modules - 3.5f to 3.5f,
        modules - 6.5f to modules - 6.5f
    )
}
