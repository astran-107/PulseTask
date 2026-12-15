// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

/**
 * Règles de compression des photos jointes — pur Kotlin, testable en JUnit. Une photo d'appareil
 * fait facilement 3 à 5 Mo (12 Mpx et plus) alors qu'on ne l'affiche qu'en miniature ou en plein
 * écran de téléphone : on la ramène à [MAX_SIDE] px de côté maximum, en JPEG qualité [JPEG_QUALITY]
 * (environ 300 à 600 Ko). Le stockage, l'export et la sauvegarde s'en trouvent allégés d'autant.
 */
object PhotoSizing {

    const val MAX_SIDE = 2048
    const val JPEG_QUALITY = 85
    /** En dessous de cette taille et de [MAX_SIDE], la photo est gardée telle quelle (pas de
     *  ré-encodage, donc aucune perte) : déjà assez légère. */
    const val KEEP_AS_IS_BYTES = 1_000_000L

    fun needsCompression(width: Int, height: Int, fileBytes: Long): Boolean =
        maxOf(width, height) > MAX_SIDE || fileBytes > KEEP_AS_IS_BYTES

    /** Facteur de sous-échantillonnage au décodage (puissance de 2) : le plus grand qui laisse
     *  encore au moins 3/4 de [MAX_SIDE] sur le grand côté. Évite de décoder 50 Mpx en mémoire
     *  pour n'en garder que 4 ; on accepte ainsi une image finale un peu sous [MAX_SIDE]. */
    fun sampleSize(width: Int, height: Int): Int {
        val longest = maxOf(width, height)
        var sample = 1
        while (longest / (sample * 2) >= MAX_SIDE * 3 / 4) sample *= 2
        return sample
    }

    /** Dimensions finales d'une image décodée en [width]×[height] : réduite proportionnellement
     *  si son grand côté dépasse [MAX_SIDE], sinon inchangée. */
    fun targetSize(width: Int, height: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (longest <= MAX_SIDE) return width to height
        val ratio = MAX_SIDE.toDouble() / longest
        return maxOf(1, Math.round(width * ratio).toInt()) to maxOf(1, Math.round(height * ratio).toInt())
    }

    /**
     * Photos orphelines à supprimer : fichiers du dossier des pièces jointes qu'aucune tâche ne
     * référence ([referenced]) ET plus vieux que [minAgeMillis]. Le délai protège les fichiers
     * « en cours » qui ne sont pas encore en base : photo choisie dans un formulaire pas encore
     * enregistré, fichier où l'appareil photo est en train d'écrire, photo d'une tâche supprimée
     * encore annulable, import en cours.
     * [files] : (nom, date de dernière modification).
     */
    fun orphans(files: List<Pair<String, Long>>, referenced: Set<String>, nowMillis: Long, minAgeMillis: Long): List<String> =
        files.filter { (name, modified) -> name !in referenced && nowMillis - modified >= minAgeMillis }
            .map { it.first }
}
