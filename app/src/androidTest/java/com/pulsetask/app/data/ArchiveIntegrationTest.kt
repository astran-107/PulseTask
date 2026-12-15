// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.pulsetask.app.notification.AlarmSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArchiveIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = 86_400_000L
    private val now = 20000 * day
    private val task = Task(title = "Ticket", note = "Zürich", intervalDays = 1, lastDoneAt = now,
        iconKey = "", recurrenceType = "ONE_SHOT", options = TaskOptions(10))
    private fun open() = Room.databaseBuilder(context, TaskDatabase::class.java, "archive-test").build()

    @Test fun delayedCleanupSurvivesRestartAndProtectsSharedPhoto() = runBlocking {
        val photo = AttachmentStorage.newCameraTargetFile(context)
        photo.writeText("test")
        try {
            val first = open()
            val dao = first.taskDao()
            val id = dao.insert(task.copy(attachmentFileName = photo.name)).toInt()
            val active = dao.insert(task.copy(recurrenceType = "DAYS", attachmentFileName = photo.name)).toInt()
            first.taskHistoryDao().insert(TaskHistory(taskId = id, doneAt = now))
            first.checklistItemDao().insert(ChecklistItem(taskId = id, label = "Suitcase"))
            val store = ArchiveStore(context, first)
            assertFalse(store.clean(now + 9 * day))
            assertTrue(store.clean(now + 15 * day))
            assertFalse(store.clean(now + 15 * day))
            assertEquals(now + 15 * day, dao.getById(id)!!.archivedAt)
            assertEquals(active, dao.getAllTasksOnce().single().id)
            first.close()
            val next = open()
            try {
                val restarted = ArchiveStore(context, next)
                restarted.clean(now + 45 * day - 1)
                assertEquals(2, next.taskDao().includingArchive().size)
                restarted.clean(now + 90 * day)
                assertNotNull(next.taskDao().getById(id))
                restarted.trashArchived(id, now + 90 * day)
                val previous = TrashRetention.days(context)
                try {
                    TrashRetention.set(context, 60)
                    restarted.clean(now + 149 * day)
                    assertNotNull(next.taskDao().getById(id))
                    repeat(2) { restarted.clean(now + 150 * day) }
                } finally { TrashRetention.set(context, previous) }
                assertNull(next.taskDao().getById(id))
                assertTrue(next.taskHistoryDao().getAll().isEmpty())
                assertTrue(next.checklistItemDao().getAll().isEmpty())
                assertTrue(photo.exists())
                assertNotNull(next.taskDao().getById(active))
            } finally { next.close() }
        } finally { photo.delete(); context.deleteDatabase("archive-test") }
        Unit
    }

    @Test fun searchRestoreAndConfirmedDeletion() = runBlocking {
        val db = open()
        val photo = AttachmentStorage.newCameraTargetFile(context)
        photo.writeText("test")
        try {
            val dao = db.taskDao()
            val store = ArchiveStore(context, db)
            val archived = task.copy(archivedAt = now)
            val id = dao.insert(archived.copy(attachmentFileName = photo.name)).toInt()
            db.withTransaction {
                repeat(1200) { dao.insert(archived.copy(title = "Other $it", note = "")) }
                repeat(2) { db.checklistItemDao().insert(ChecklistItem(taskId = id, label = "Suitcase $it")) }
            }
            val rows = dao.archive().first()
            assertEquals(1201, rows.count { it.matches(" ") })
            listOf(" ticket ", "ZÜRICH", "SUIT").forEach { q -> assertEquals(id, rows.single { it.matches(q) }.id) }
            val restored = store.restore(id)!!
            assertFalse(restored.isOneShotDone)
            assertEquals(0L, restored.archivedAt)
            assertEquals(2, db.checklistItemDao().getForTaskOnce(id).size)
            store.delete(id)
            assertTrue(photo.exists())
            dao.update(archived.copy(id = id, attachmentFileName = photo.name))
            store.trashArchived(id)
            repeat(2) { store.delete(id) }
            assertFalse(photo.exists())
            assertNull(dao.getById(id))
        } finally { db.close(); photo.delete(); context.deleteDatabase("archive-test") }
        Unit
    }

    @Test fun independentAlarmsCanBeEditedAndCancelled() {
        val scheduler = com.pulsetask.app.notification.NotificationScheduler
        val t = task.copy(id = 12001, lastDoneAt = 0, targetDate = System.currentTimeMillis() + 8 * day,
            notifyHour = 14, notifyAdvance = "2D,30M", options = TaskOptions(delivery = Delivery.SILENT))
        fun pending(slot: String) = android.app.PendingIntent.getBroadcast(context, 0,
            android.content.Intent(context, com.pulsetask.app.notification.ReminderReceiver::class.java).apply {
                action = com.pulsetask.app.notification.ReminderReceiver.ACTION_TASK_REMINDER
                data = android.net.Uri.parse("pulsetask://reminder/$slot/12001")
            }, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_NO_CREATE)
        val edited = t.copy(notifyAdvance = "2D,1H")
        try {
            scheduler.scheduleForTask(context, t)
            val original = pending("early-2D")
            assertNotNull(original)
            assertNotNull(pending("early-30M"))
            scheduler.scheduleForTask(context, edited, t)
            assertEquals(original, pending("early-2D"))
            assertNull(pending("early-30M"))
            assertNotNull(pending("early-1H"))
            assertNotNull(pending("due"))
            scheduler.cancelForTask(context, edited)
            assertNull(pending("due"))
            assertNull(pending("early-2D"))
            assertNull(pending("early-1H"))
        } finally {
            scheduler.cancelForTask(context, t)
            scheduler.cancelForTask(context, edited)
        }
    }

    @Test fun soundInheritanceAndScreenMode() {
        val defaults = AlarmSettings.read(context)
        val inherited = AlarmSettings.forTask(context, task)
        assertEquals(defaults.sound, inherited.sound)
        assertEquals(defaults.vibrate, inherited.vibrate)
        val custom = task.copy(options = TaskOptions(delivery = Delivery.ALARM,
            taskSound = "content://media/test", taskVibrate = false, alarmMinutes = 2))
        val resolved = AlarmSettings.forTask(context, custom)
        assertEquals("content://media/test", resolved.sound)
        assertFalse(resolved.fullScreen)
        assertFalse(resolved.vibrate)
        assertEquals(2, resolved.minutes)
        assertTrue(AlarmSettings.forTask(context,
            custom.copy(options = custom.options.copy(delivery = Delivery.FULL_SCREEN))).fullScreen)
    }
}
