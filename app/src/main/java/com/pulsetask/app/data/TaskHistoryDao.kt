// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskHistoryDao {

    @Query("SELECT * FROM task_history WHERE taskId = :taskId ORDER BY doneAt DESC")
    fun getForTask(taskId: Int): Flow<List<TaskHistory>>

    // Tâches ayant au moins une réalisation depuis :since (utilisé pour « fait aujourd'hui »)
    @Query("SELECT DISTINCT taskId FROM task_history WHERE doneAt >= :since")
    fun getTaskIdsDoneSince(since: Long): Flow<List<Int>>

    @Query("SELECT COUNT(*) FROM task_history WHERE taskId = :taskId AND doneAt >= :since")
    suspend fun countForTaskSince(taskId: Int, since: Long): Int

    @Insert
    suspend fun insert(entry: TaskHistory)

    @Insert
    suspend fun insertAll(entries: List<TaskHistory>)

    // Keeps only the :keep most recent entries for a task
    @Query("""
        DELETE FROM task_history
        WHERE taskId = :taskId
          AND id NOT IN (
              SELECT id FROM task_history
              WHERE taskId = :taskId
              ORDER BY doneAt DESC
              LIMIT :keep
          )
    """)
    suspend fun trimForTask(taskId: Int, keep: Int)

    // Deletes the single most recent entry (used by undo)
    @Query("""
        DELETE FROM task_history
        WHERE id = (
            SELECT id FROM task_history
            WHERE taskId = :taskId
            ORDER BY doneAt DESC
            LIMIT 1
        )
    """)
    suspend fun deleteLatestForTask(taskId: Int)

    @Query("SELECT * FROM task_history ORDER BY taskId, doneAt")
    suspend fun getAll(): List<TaskHistory>

    /** Même chose en continu (calendrier : un « Fait » pendant qu'il est affiché s'y voit aussitôt). */
    @Query("SELECT * FROM task_history WHERE doneAt >= :start AND doneAt < :end ORDER BY taskId, doneAt")
    fun historyBetween(start: Long, end: Long): Flow<List<TaskHistory>>

    @Query("DELETE FROM task_history WHERE taskId = :taskId")
    suspend fun deleteForTask(taskId: Int)

    @Query("DELETE FROM task_history")
    suspend fun deleteAll()
}

