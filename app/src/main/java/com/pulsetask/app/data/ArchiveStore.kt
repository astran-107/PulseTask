// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import androidx.core.content.edit
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.room.Relation
import androidx.room.withTransaction
import androidx.work.*
import com.pulsetask.app.widget.PulseTaskWidget
import java.util.concurrent.TimeUnit

const val DAY_MS = 86_400_000L

object TrashRetention {
    private fun prefs(context: Context) = context.getSharedPreferences("trash", Context.MODE_PRIVATE)
    fun days(context: Context) = prefs(context).getInt("days", 30).coerceAtLeast(0)
    fun set(context: Context, days: Int) {
        require(days >= 0)
        prefs(context).edit { putInt("days", days) }
    }
}

fun Task.applyCompletionPolicy(now: Long): Task {
    if (!isOneShotDone || archivedAt > 0) return this
    val delay = options.archiveAfterDays
    return if (delay >= 0 && lastDoneAt <= now - delay * 86_400_000L) copy(archivedAt = now, inTrash = options.trashOnCompletion) else this
}

// Room batches labels by parent ID. Search the projection locally for Unicode case folding
// (SQLite NOCASE only folds ASCII), without re-querying on each keystroke.
data class ArchiveRow(
    val id: Int, val title: String, val note: String, val archivedAt: Long,
    @Relation(parentColumn = "id", entityColumn = "taskId", entity = ChecklistItem::class, projection = ["label"])
    val labels: List<String>,
    val inTrash: Boolean = false
) {
    fun matches(query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || title.contains(q, true) || note.contains(q, true) || labels.any { it.contains(q, true) }
    }
}

class ArchiveStore(private val context: Context, private val db: TaskDatabase) {
    private val dao = db.taskDao()

    suspend fun restore(id: Int, expectedTrash: Boolean = false): Task? = db.withTransaction {
        val task = dao.getById(id)?.takeIf { it.archivedAt > 0 && it.inTrash == expectedTrash }
            ?: return@withTransaction null
        task.copy(archivedAt = 0, inTrash = false,
            lastDoneAt = if (task.isOneShotDone) 0L else task.lastDoneAt,
            alarmSnoozedUntil = 0).also { dao.update(it) }
    }

    suspend fun trashArchived(id: Int, now: Long = System.currentTimeMillis()) = db.withTransaction {
        dao.getById(id)?.takeIf { it.archivedAt > 0 && !it.inTrash }?.let {
            dao.update(it.copy(archivedAt = now, inTrash = true))
        }
    }

    private suspend fun remove(task: Task) {
        db.checklistItemDao().deleteForTask(task.id)
        db.taskHistoryDao().deleteForTask(task.id)
        dao.delete(task)
    }

    suspend fun releasePhoto(name: String?) {
        if (name == null || !AttachmentPaths.isSafeName(name)) return
        // Only after the removal commits. Serialize the final reference check with other writers.
        db.withTransaction {
            if (!dao.hasAttachmentReference(name)) AttachmentStorage.delete(context, name)
        }
    }

    suspend fun delete(id: Int) {
        val removed = db.withTransaction {
            dao.getById(id)?.takeIf { it.archivedAt > 0 && it.inTrash }?.also { remove(it) }
        }
        releasePhoto(removed?.attachmentFileName)
    }

    suspend fun clean(now: Long = System.currentTimeMillis()): Boolean {
        val (moved, removed) = db.withTransaction {
            val count = dao.archiveCompleted(now)
            val days = TrashRetention.days(context)
            val expired = if (days == 0) emptyList() else dao.expired(now - days * DAY_MS)
            expired.forEach { remove(it) }
            count to expired
        }
        removed.mapNotNull { it.attachmentFileName }.distinct().forEach { releasePhoto(it) }
        return moved > 0
    }
}

class ArchiveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (ArchiveStore(applicationContext, TaskDatabase.getInstance(applicationContext)).clean()) {
            PulseTaskWidget().updateAll(applicationContext)
        }
        Result.success()
    } catch (e: java.util.concurrent.CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "archive-maintenance", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<ArchiveWorker>(6, TimeUnit.HOURS).build()
            )
        }
    }
}
