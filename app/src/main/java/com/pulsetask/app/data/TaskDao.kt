// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Query("SELECT * FROM tasks WHERE archivedAt = 0")
    fun getAllTasks(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE archivedAt = 0")
    suspend fun getAllTasksOnce(): List<Task>

    @Query("SELECT * FROM tasks WHERE archivedAt = 0 AND recurrenceType = 'ONE_SHOT' AND targetDate = 0")
    suspend fun undatedTasks(): List<Task>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): Task?

    @Query("UPDATE tasks SET alarmSnoozedUntil = 0 WHERE id = :taskId AND alarmSnoozedUntil = :deadline")
    suspend fun consumeAlarmSnooze(taskId: Int, deadline: Long): Int

    @Query("SELECT EXISTS(SELECT 1 FROM tasks WHERE attachmentFileName = :fileName)")
    suspend fun hasAttachmentReference(fileName: String): Boolean

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()

    @Query("SELECT DISTINCT attachmentFileName FROM tasks WHERE attachmentFileName IS NOT NULL")
    suspend fun referencedPhotos(): List<String>

    @Query("SELECT * FROM tasks")
    suspend fun includingArchive(): List<Task>

    @androidx.room.Transaction
    @Query("SELECT id, title, note, archivedAt, inTrash FROM tasks WHERE archivedAt > 0 ORDER BY archivedAt DESC, id DESC")
    fun archive(): Flow<List<ArchiveRow>>

    @Query("""UPDATE tasks SET archivedAt = :now, inTrash = trashOnCompletion WHERE archivedAt = 0 AND recurrenceType = 'ONE_SHOT'
        AND lastDoneAt > 0 AND archiveAfterDays >= 0 AND lastDoneAt <= :now - archiveAfterDays * 86400000""")
    suspend fun archiveCompleted(now: Long): Int

    @Query("SELECT * FROM tasks WHERE archivedAt > 0 AND inTrash = 1 AND archivedAt <= :cutoff")
    suspend fun expired(cutoff: Long): List<Task>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: Task): Long

    @Update
    suspend fun update(task: Task)

    @Delete
    suspend fun delete(task: Task)
}
