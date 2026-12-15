// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.data.isOneShotDone

/**
 * Règles PURES de la liste principale (aucune dépendance Android, testables en JUnit) : quelles
 * tâches s'affichent, dans quelle section, et à quelle place dans la LazyColumn de [MainScreen].
 */
data class TaskListSections(
    /** Tâches restant après le filtre (« Aujourd'hui » ou catégorie) et la recherche. */
    val all: List<Task>,
    val active: List<Task>,
    /** « Un jour » : ponctuelles sans date. */
    val someday: List<Task>,
    val paused: List<Task>,
    /** Ponctuelles terminées. */
    val done: List<Task>
) {
    /**
     * Place de la carte [id] dans la LazyColumn : mêmes sections, même ordre qu'à l'écran. Liste
     * filtrée vide : un élément en tête (« Tout est fait » ou « Aucune tâche ne correspond ») ;
     * chaque section non vide après les actives a son en-tête. `null` si la carte n'est pas affichée.
     */
    fun indexOf(id: Int): Int? {
        var i = if (all.isEmpty()) 1 else 0
        active.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { return i + it }
        i += active.size
        for (section in listOf(someday, paused, done)) {
            if (section.isEmpty()) continue
            i += 1   // en-tête de section
            section.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { return i + it }
            i += section.size
        }
        return null
    }

    companion object {
        // Search the same fields as Archive and Trash.
        fun matchesSearch(task: Task, query: String, checklistLabels: Map<Int, List<String>>): Boolean =
            query.isBlank() ||
                task.title.contains(query, ignoreCase = true) ||
                task.note.contains(query, ignoreCase = true) ||
                checklistLabels[task.id].orEmpty().any { it.contains(query, ignoreCase = true) }

        /** Un seul filtre à la fois : « Aujourd'hui » l'emporte sur la catégorie ; puis la
         *  recherche ([matchesSearch]). */
        fun of(
            tasks: List<Task>,
            todayFilter: Boolean,
            category: String?,
            searchQuery: String,
            nowMillis: Long,
            checklistLabels: Map<Int, List<String>> = emptyMap()
        ): TaskListSections {
            val query = searchQuery.trim()
            val all = ArrayList<Task>()
            val active = ArrayList<Task>()
            val someday = ArrayList<Task>()
            val paused = ArrayList<Task>()
            val done = ArrayList<Task>()
            for (task in tasks) {
                if (todayFilter) {
                    if (!TaskRules.isDueToday(task, nowMillis)) continue
                } else if (category != null && task.iconKey != category) continue
                if (query.isNotEmpty() && !matchesSearch(task, query, checklistLabels)) continue
                all.add(task)
                when {
                    task.isOneShotDone -> done.add(task)
                    task.isDisabled -> paused.add(task)
                    task.recurrenceType == "ONE_SHOT" && task.targetDate == 0L -> someday.add(task)
                    else -> active.add(task)
                }
            }
            return TaskListSections(all, active, someday, paused, done)
        }
    }
}

/**
 * Barre de filtre par catégorie. Il faut toujours ≥ 2 catégories (sinon filtrer ne sert à rien),
 * PUIS l'une des deux conditions :
 *  • diversité : ≥ [MIN_CATEGORIES] catégories ayant chacune ≥ [MIN_TASKS_PER_CATEGORY] tâches ;
 *  • volume    : liste totale ≥ [MIN_TOTAL_TASKS] tâches (rattrape les listes longues déséquilibrées).
 */
object CategoryFilterRules {
    const val MIN_TASKS_PER_CATEGORY = 3
    const val MIN_CATEGORIES = 3
    const val MIN_TOTAL_TASKS = 12

    /** Catégories réellement utilisées (icônes en jeu), dans l'ordre [order] du sélecteur d'icônes. */
    fun usedCategories(tasks: List<Task>, order: List<String>): List<String> {
        val present = tasks.mapTo(HashSet()) { it.iconKey }
        return order.filter { it in present }
    }

    fun shouldShow(tasks: List<Task>): Boolean {
        val counts = tasks.groupingBy { it.iconKey }.eachCount()
        val diverseEnough = counts.count { it.value >= MIN_TASKS_PER_CATEGORY } >= MIN_CATEGORIES
        val longList      = tasks.size >= MIN_TOTAL_TASKS
        return counts.size >= 2 && (diverseEnough || longList)
    }
}
