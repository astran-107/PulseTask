// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Rangée « Fréquentes » du formulaire de création. */
class FrequentIconsTest {

    // Même ordre que la grille du formulaire (TaskIcons.taskIconOptions).
    private val grid = listOf("moto", "car", "bike", "home", "security", "health", "shopping", "pets",
        "garden", "tools", "hobby", "sport", "work", "admin", "task")

    private fun task(id: Int, icon: String) = Task(id = id, title = "Tâche $id", intervalDays = 7, lastDoneAt = 0L, iconKey = icon)

    @Test fun `une categorie choisie une seule fois n'est pas frequente`() {
        assertEquals(emptyList<String>(), FrequentIcons.frequent(listOf("car", "home", "admin"), grid))
        assertEquals(listOf("car"), FrequentIcons.frequent(listOf("car", "home", "car"), grid))
    }

    @Test fun `trois categories au plus, les plus utilisees`() {
        val history = listOf("admin", "admin", "admin", "hobby", "hobby", "shopping", "shopping", "shopping", "car", "car", "car", "car")
        // car 4, admin 3, shopping 3, hobby 2 → hobby écartée
        assertEquals(listOf("car", "shopping", "admin"), FrequentIcons.frequent(history, grid))
    }

    @Test fun `affichees dans l'ordre de la grille, pas par nombre d'utilisations`() {
        val history = listOf("admin", "admin", "admin", "moto", "moto")
        assertEquals(listOf("moto", "admin"), FrequentIcons.frequent(history, grid))
    }

    @Test fun `a egalite, la plus recemment utilisee l'emporte`() {
        val history = listOf("bike", "bike", "garden", "garden", "pets", "pets", "work", "work")
        // 4 catégories à 2 utilisations : bike est la plus ancienne, elle sort
        assertEquals(listOf("pets", "garden", "work"), FrequentIcons.frequent(history, grid))
    }

    @Test fun `une cle inconnue de la grille est ignoree`() {
        assertEquals(listOf("car"), FrequentIcons.frequent(listOf("old", "old", "car", "car"), grid))
    }

    @Test fun `l'historique garde les 20 dernieres creations`() {
        var history = emptyList<String>()
        repeat(25) { history = FrequentIcons.record(history, if (it < 5) "moto" else "car") }
        assertEquals(FrequentIcons.HISTORY_SIZE, history.size)
        assertEquals(listOf("car"), FrequentIcons.frequent(history, grid))   // les 5 « moto » sont sorties
        assertEquals("car", history.last())
    }

    @Test fun `amorcage depuis les taches existantes, dans l'ordre de creation`() {
        val tasks = listOf(task(3, "car"), task(1, "home"), task(2, ""), task(4, "shopping"))
        assertEquals(listOf("home", "car", "shopping"), FrequentIcons.seedFrom(tasks))
        val many = (1..30).map { task(it, if (it <= 10) "moto" else "admin") }
        assertEquals(List(20) { "admin" }, FrequentIcons.seedFrom(many))      // les 20 plus récentes
    }

    @Test fun `autre, preselectionnee, n'est jamais enregistree`() {
        var history = listOf("car", "car")
        repeat(10) { history = FrequentIcons.record(history, FrequentIcons.DEFAULT_KEY) }
        assertEquals(listOf("car", "car"), history)
    }

    @Test fun `autre n'apparait jamais dans la rangee, meme deja dans l'historique`() {
        val history = listOf("task", "task", "task", "car", "car")   // historique d'avant la 4.6.0
        assertEquals(listOf("car"), FrequentIcons.frequent(history, grid))
    }

    @Test fun `l'amorcage ignore la categorie autre`() {
        val tasks = listOf(task(1, "task"), task(2, "home"), task(3, "task"))
        assertEquals(listOf("home"), FrequentIcons.seedFrom(tasks))
    }
}
