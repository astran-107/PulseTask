// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

private data class TaskSortKey(val task: Task, val priority: Int, val dueAt: Long, val minuteOfDay: Int, val originalDue: Long, val previousPosition: Int)

private val taskSortOrder = compareBy(TaskSortKey::priority, TaskSortKey::dueAt, TaskSortKey::minuteOfDay, TaskSortKey::originalDue, TaskSortKey::previousPosition)

internal fun List<Task>.sortedForTaskList(previousOrder: Map<Int, Int> = emptyMap()): List<Task> =
    map { task ->
        val priority = task.sortPriority()
        val due = task.effectiveDueAt
        val scheduled = priority == 0 && task.notifyHour in 0..23
        TaskSortKey(task, priority, if (priority == 0) DateLogic.startOfDay(due) else due,
            if (scheduled) task.notifyHour * 60 + task.options.dueMinute else 11 * 60, due,
            previousOrder[task.id] ?: Int.MAX_VALUE)
    }
        .sortedWith(taskSortOrder)
        .map(TaskSortKey::task)

class TaskRepository(private val dao: TaskDao) {

    fun tasksForDay(currentDay: Flow<Long>): Flow<List<Task>> =
        dao.getAllTasks().distinctUntilChanged()
            .combine(currentDay) { tasks, _ -> tasks.sortedForTaskList() }
            .flowOn(Dispatchers.Default)

    suspend fun getById(id: Int): Task? = dao.getById(id)
    suspend fun update(task: Task)  = dao.update(task)
    suspend fun insert(task: Task): Long = dao.insert(task)
    suspend fun deleteAll()         = dao.deleteAll()
}

// Priorité de tri :
// 0 = actives (récurrentes + ONE_SHOT date fixe non faite)
// 1 = ONE_SHOT "à faire un jour"
// 2 = en pause
// 3 = ONE_SHOT terminées
private fun Task.sortPriority(): Int = when {
    recurrenceType == "ONE_SHOT" && lastDoneAt > 0L    -> 3
    isDisabled                                          -> 2
    recurrenceType == "ONE_SHOT" && targetDate == 0L   -> 1
    else                                               -> 0
}
