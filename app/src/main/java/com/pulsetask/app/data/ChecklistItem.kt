// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Un article de la checklist d'une tâche (accessoire optionnel, comme la note ou la photo :
 *  une tâche est « une liste » dès qu'elle a au moins un article — pas de type dédié).
 *  Même principe de rattachement que [TaskHistory] : `taskId` simple, sans clé étrangère,
 *  le nettoyage à la suppression d'une tâche est fait par le ViewModel. */
@Entity(tableName = "task_checklist_item", indices = [androidx.room.Index("taskId")])
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val taskId: Int,
    val label: String,
    @ColumnInfo(defaultValue = "0") val isChecked: Boolean = false,
    @ColumnInfo(defaultValue = "0") val position: Int = 0
)

data class ChecklistLabel(val taskId: Int, val label: String)
