// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ChecklistItemDao {

    @Query("SELECT * FROM task_checklist_item WHERE taskId = :taskId ORDER BY position, id")
    abstract suspend fun getForTaskOnce(taskId: Int): List<ChecklistItem>

    // Version « live » pour la page d'actions (cocher/ajouter se reflète tout de suite)
    @Query("SELECT * FROM task_checklist_item WHERE taskId = :taskId ORDER BY position, id")
    abstract fun getForTask(taskId: Int): Flow<List<ChecklistItem>>

    @Query("UPDATE task_checklist_item SET isChecked = :checked WHERE id = :id")
    abstract suspend fun setChecked(id: Int, checked: Boolean)

    // Restaure les cases cochées d'avant un « Fait » annulé
    @Query("UPDATE task_checklist_item SET isChecked = 1 WHERE id IN (:ids)")
    abstract suspend fun checkAll(ids: List<Int>)

    // Remise à zéro de la liste à chaque « Fait » d'une tâche récurrente
    @Query("UPDATE task_checklist_item SET isChecked = 0 WHERE taskId = :taskId")
    abstract suspend fun uncheckAllForTask(taskId: Int)

    @Query("SELECT COALESCE(MAX(position), -1) FROM task_checklist_item WHERE taskId = :taskId")
    abstract suspend fun maxPosition(taskId: Int): Int

    @Insert
    abstract suspend fun insert(item: ChecklistItem)

    @Query("SELECT * FROM task_checklist_item ORDER BY taskId, position, id")
    abstract suspend fun getAll(): List<ChecklistItem>

    // Version « live » de toutes les listes : la recherche porte aussi sur leurs éléments
    @Query("SELECT taskId, label FROM task_checklist_item WHERE taskId IN (SELECT id FROM tasks WHERE archivedAt = 0) ORDER BY taskId, position, id")
    abstract fun getLabels(): Flow<List<ChecklistLabel>>

    @Insert
    abstract suspend fun insertAll(items: List<ChecklistItem>)

    @Query("DELETE FROM task_checklist_item WHERE taskId = :taskId")
    abstract suspend fun deleteForTask(taskId: Int)

    @Query("DELETE FROM task_checklist_item")
    abstract suspend fun deleteAll()

    /** Remplace toute la liste d'une tâche (sauvegarde du formulaire) : l'état coché des
     *  articles conservés voyage dans [items], les positions suivent l'ordre de la liste. */
    @Transaction
    open suspend fun replaceForTask(taskId: Int, items: List<ChecklistItem>) {
        deleteForTask(taskId)
        insertAll(items.mapIndexed { index, item -> item.copy(id = 0, taskId = taskId, position = index) })
    }
}
