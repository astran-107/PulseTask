// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskMigrationTest {
    @Test
    fun migrationPreservesDataAndAddsAnchorAndAlarmSnooze() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-14-16-test"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { legacy ->
                legacy.execSQL("""
                    CREATE TABLE tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL,
                        intervalDays INTEGER NOT NULL, lastDoneAt INTEGER NOT NULL, iconKey TEXT NOT NULL,
                        snoozedUntil INTEGER NOT NULL DEFAULT 0, note TEXT NOT NULL DEFAULT '',
                        recurrenceType TEXT NOT NULL DEFAULT 'DAYS', weekDays INTEGER NOT NULL DEFAULT 0,
                        monthDays INTEGER NOT NULL DEFAULT 0, isDisabled INTEGER NOT NULL DEFAULT 0,
                        targetDate INTEGER NOT NULL DEFAULT 0, notifyHour INTEGER NOT NULL DEFAULT -1,
                        notifyAdvance TEXT NOT NULL DEFAULT '', attachmentFileName TEXT DEFAULT NULL
                    )
                """.trimIndent())
                legacy.execSQL("CREATE TABLE task_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, taskId INTEGER NOT NULL, doneAt INTEGER NOT NULL)")
                legacy.execSQL("""
                    CREATE TABLE task_checklist_item (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, taskId INTEGER NOT NULL,
                        label TEXT NOT NULL, isChecked INTEGER NOT NULL DEFAULT 0, position INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent())
                legacy.execSQL("INSERT INTO tasks (id, title, intervalDays, lastDoneAt, iconKey, notifyHour) VALUES (9, 'Saved task', 2, 10, 'home', 22)")
                legacy.execSQL("INSERT INTO task_history (taskId, doneAt) VALUES (9, 10)")
                legacy.execSQL("INSERT INTO task_checklist_item (taskId, label, isChecked) VALUES (9, 'Saved item', 1)")
                legacy.execSQL("INSERT INTO tasks (title, intervalDays, lastDoneAt, iconKey, recurrenceType, notifyAdvance) VALUES ('Done', 1, 123, '', 'ONE_SHOT', 'J3')")
                legacy.version = 14
            }

            val database = Room.databaseBuilder(context, TaskDatabase::class.java, name)
                .addMigrations(TaskDatabase.MIGRATION_14_15, TaskDatabase.MIGRATION_15_16, TaskDatabase.migration16To17(7), TaskDatabase.MIGRATION_17_18).build()
            try {
                    val migrated = database.openHelper.writableDatabase
                    assertEquals(18, migrated.version)
                    migrated.query("SELECT title, notifyHour, recurrenceStartDay, alarmSnoozedUntil FROM tasks WHERE id = 9").use {
                        check(it.moveToFirst())
                        assertEquals("Saved task", it.getString(0))
                        assertEquals(22, it.getInt(1))
                        assertNull(if (it.isNull(2)) null else it.getLong(2))
                        assertEquals(0L, it.getLong(3))
                    }
                    migrated.query("SELECT archiveAfterDays, archivedAt, lastDoneAt, notifyAdvance FROM tasks WHERE title = 'Done'").use {
                        check(it.moveToFirst())
                        assertEquals(7, it.getInt(0))
                        assertEquals(0L, it.getLong(1))
                        assertEquals(123L, it.getLong(2))
                        assertEquals("J3", it.getString(3))
                    }
                    migrated.query("SELECT doneAt FROM task_history WHERE taskId = 9").use {
                        check(it.moveToFirst())
                        assertEquals(10L, it.getLong(0))
                    }
                    migrated.query("SELECT label, isChecked FROM task_checklist_item WHERE taskId = 9").use {
                        check(it.moveToFirst())
                        assertEquals("Saved item", it.getString(0))
                        assertEquals(1, it.getInt(1))
                    }
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
