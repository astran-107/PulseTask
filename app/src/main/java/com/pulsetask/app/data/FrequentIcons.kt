// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

/**
 * Rangée « Fréquentes » du formulaire de création : les catégories choisies le plus souvent lors
 * des dernières créations de tâches. Règles pures, testées en JUnit.
 *
 * L'historique compte les CRÉATIONS (pas les tâches existantes) : une tâche ponctuelle « Achat »
 * disparaît une fois faite, mais la catégorie reste fréquente pour la prochaine création.
 */
object FrequentIcons {
    /** Nombre de créations prises en compte. */
    const val HISTORY_SIZE = 20
    /** Une catégorie choisie une seule fois n'est pas « fréquente ». */
    const val MIN_USES = 2
    /** Nombre maximal de catégories dans la rangée. */
    const val MAX_SHOWN = 3
    /**
     * Catégorie « Autre », présélectionnée à la création : choisir une icône n'est pas obligatoire.
     * Jamais comptée ni affichée dans la rangée, puisqu'elle est déjà sélectionnée.
     */
    const val DEFAULT_KEY = "task"

    /** Ajoute la catégorie d'une nouvelle tâche à l'historique (la plus récente en dernier). */
    fun record(history: List<String>, iconKey: String): List<String> =
        if (iconKey == DEFAULT_KEY || iconKey.isEmpty()) history else (history + iconKey).takeLast(HISTORY_SIZE)

    /**
     * Historique de départ pour un appareil qui a déjà des tâches (mise à jour de l'appli) : les
     * catégories des tâches existantes dans l'ordre de création (les ids croissent à chaque
     * création), pour que la rangée serve tout de suite au lieu d'attendre plusieurs créations.
     */
    fun seedFrom(tasks: List<Task>): List<String> =
        tasks.sortedBy { it.id }.map { it.iconKey }.filter { it.isNotEmpty() && it != DEFAULT_KEY }.takeLast(HISTORY_SIZE)

    /**
     * Catégories à afficher : utilisées au moins [MIN_USES] fois, les [MAX_SHOWN] plus utilisées
     * (à égalité, la plus récente), présentées dans l'ordre de la grille pour qu'une place ne
     * change pas à chaque création. Une clé absente de la grille est ignorée.
     */
    fun frequent(history: List<String>, gridOrder: List<String>): List<String> {
        val counts = history.groupingBy { it }.eachCount()
        val lastUse = history.withIndex().associate { (index, key) -> key to index }
        return counts.keys
            .filter { counts.getValue(it) >= MIN_USES && it in gridOrder && it != DEFAULT_KEY }
            .sortedWith(compareByDescending<String> { counts.getValue(it) }.thenByDescending { lastUse.getValue(it) })
            .take(MAX_SHOWN)
            .sortedBy { gridOrder.indexOf(it) }
    }
}
