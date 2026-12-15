// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import com.pulsetask.app.PARIS
import com.pulsetask.app.data.Task
import com.pulsetask.app.ms
import com.pulsetask.app.withTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Liste principale : filtres, recherche, sections et place des cartes. Mercredi 14 octobre 2026, 10h, Paris. */
class TaskListSectionsTest {

    private val now = ms(PARIS, 2026, 10, 14, 10)

    private fun task(id: Int, title: String = "Tâche $id", icon: String = "home", lastDoneAt: Long = 0L,
                     recurrence: String = "DAYS", interval: Int = 7, targetDate: Long = 0L,
                     disabled: Boolean = false) = Task(
        id = id, title = title, intervalDays = interval, lastDoneAt = lastDoneAt, iconKey = icon,
        recurrenceType = recurrence, targetDate = targetDate, isDisabled = disabled
    )

    // Une tâche de chaque sorte, dans l'ordre où le dépôt les rend.
    private fun sample() = listOf(
        task(1, "Vidange", icon = "car", lastDoneAt = ms(PARIS, 2026, 10, 1)),          // en retard (dû le 8)
        task(2, "Arrosage", icon = "garden", lastDoneAt = ms(PARIS, 2026, 10, 12)),     // dû le 19
        task(3, "Garage", recurrence = "ONE_SHOT", interval = 0),                        // « Un jour »
        task(4, "Filtre", disabled = true),                                              // en pause
        task(5, "Courses", icon = "shopping", recurrence = "ONE_SHOT", interval = 0,
             targetDate = ms(PARIS, 2026, 10, 10), lastDoneAt = ms(PARIS, 2026, 10, 10)) // terminée
    )

    @Test fun `sans filtre - chaque tache dans sa section`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "", nowMillis = now)
        assertEquals(listOf(1, 2), s.active.map { it.id })
        assertEquals(listOf(3), s.someday.map { it.id })
        assertEquals(listOf(4), s.paused.map { it.id })
        assertEquals(listOf(5), s.done.map { it.id })
        assertEquals(5, s.all.size)
    }

    @Test fun `filtre Aujourd'hui - en retard et du jour seulement`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = true, category = null, searchQuery = "", nowMillis = now)
        assertEquals(listOf(1), s.all.map { it.id })
    }

    @Test fun `filtre Aujourd'hui l'emporte sur la categorie`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = true, category = "garden", searchQuery = "", nowMillis = now)
        assertEquals(listOf(1), s.all.map { it.id })
    }

    @Test fun `filtre par categorie`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = false, category = "garden", searchQuery = "", nowMillis = now)
        assertEquals(listOf(2), s.all.map { it.id })
    }

    @Test fun `recherche dans le titre, sans tenir compte des majuscules, combinee au filtre`() = withTimeZone(PARIS) {
        val all = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "VIDA", nowMillis = now)
        assertEquals(listOf(1), all.all.map { it.id })
        val blank = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "  ", nowMillis = now)
        assertEquals(5, blank.all.size)
        val filtered = TaskListSections.of(sample(), todayFilter = false, category = "garden", searchQuery = "vida", nowMillis = now)
        assertTrue(filtered.all.isEmpty())
    }

    // Courses (5) et Vidange (1) ont une liste ; Arrosage (2) n'en a pas.
    private val labels = mapOf(
        5 to listOf("Lait demi-écrémé", "Œufs"),
        1 to listOf("Huile 5W30", "Filtre à huile")
    )

    @Test fun `recherche dans les elements de liste`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "LAIT",
            nowMillis = now, checklistLabels = labels)
        assertEquals(listOf(5), s.all.map { it.id })
    }

    @Test fun `recherche - titre ou element, chaque tache une seule fois`() = withTimeZone(PARIS) {
        // « filtre » : titre de la tâche 4, élément de la tâche 1.
        val s = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "filtre",
            nowMillis = now, checklistLabels = labels)
        assertEquals(listOf(1, 4), s.all.map { it.id })
    }

    @Test fun `recherche dans les elements - combinee au filtre de categorie`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = false, category = "garden", searchQuery = "huile",
            nowMillis = now, checklistLabels = labels)
        assertTrue(s.all.isEmpty())
    }

    @Test fun `matchesSearch - recherche vide, titre, element, rien`() {
        val courses = sample().first { it.id == 5 }
        assertTrue(TaskListSections.matchesSearch(courses, "  ", labels))
        assertTrue(TaskListSections.matchesSearch(courses, "cour", labels))
        assertTrue(TaskListSections.matchesSearch(courses, "œufs", labels))
        assertFalse(TaskListSections.matchesSearch(courses, "huile", labels))
        assertFalse(TaskListSections.matchesSearch(courses, "lait", emptyMap()))
    }

    @Test fun `place des cartes - en-tete avant chaque section suivant les actives`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "", nowMillis = now)
        assertEquals(0, s.indexOf(1))
        assertEquals(1, s.indexOf(2))
        assertEquals(3, s.indexOf(3))   // en-tête « Un jour » en 2
        assertEquals(5, s.indexOf(4))   // en-tête « En pause » en 4
        assertEquals(7, s.indexOf(5))   // en-tête « Terminées » en 6
        assertNull(s.indexOf(99))
    }

    @Test fun `place des cartes - section vide sans en-tete`() = withTimeZone(PARIS) {
        val tasks = sample().filter { it.id != 3 && it.id != 4 }
        val s = TaskListSections.of(tasks, todayFilter = false, category = null, searchQuery = "", nowMillis = now)
        assertEquals(3, s.indexOf(5))   // actives 0-1, en-tête « Terminées » en 2
    }

    @Test fun `liste filtree vide - un element en tete`() = withTimeZone(PARIS) {
        val s = TaskListSections.of(sample(), todayFilter = false, category = null, searchQuery = "introuvable", nowMillis = now)
        assertTrue(s.all.isEmpty())
        assertNull(s.indexOf(1))
    }

    @Test fun `barre de categories - au moins 2 categories et assez de diversite ou de volume`() {
        fun many(icon: String, n: Int, from: Int) = (0 until n).map { task(from + it, icon = icon) }
        // Une seule catégorie, même nombreuse : pas de barre.
        assertFalse(CategoryFilterRules.shouldShow(many("home", 20, 0)))
        // 3 catégories à 3 tâches : diversité suffisante.
        assertTrue(CategoryFilterRules.shouldShow(many("home", 3, 0) + many("car", 3, 10) + many("garden", 3, 20)))
        // 2 catégories, 11 tâches : ni diversité ni volume.
        assertFalse(CategoryFilterRules.shouldShow(many("home", 9, 0) + many("car", 2, 10)))
        // 2 catégories, 12 tâches : volume suffisant.
        assertTrue(CategoryFilterRules.shouldShow(many("home", 10, 0) + many("car", 2, 10)))
    }

    @Test fun `categories utilisees - dans l'ordre du selecteur`() {
        val used = CategoryFilterRules.usedCategories(
            listOf(task(1, icon = "garden"), task(2, icon = "car"), task(3, icon = "garden")),
            order = listOf("moto", "car", "home", "garden")
        )
        assertEquals(listOf("car", "garden"), used)
    }

    @Test fun noteSearchIgnoresCaseAndAccidentalSpaces() {
        val task = sample().first().copy(note = "Collect the parcel")
        val results = TaskListSections.of(listOf(task), false, null, "  PARCEL ", now)
        assertEquals(listOf(task), results.all)
    }
}
