// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Task::class, TaskHistory::class, ChecklistItem::class], version = 18, exportSchema = false)
abstract class TaskDatabase : RoomDatabase() {

    abstract fun taskDao(): TaskDao
    abstract fun taskHistoryDao(): TaskHistoryDao
    abstract fun checklistItemDao(): ChecklistItemDao

    companion object {
        @Volatile
        private var INSTANCE: TaskDatabase? = null

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN recurrenceType TEXT NOT NULL DEFAULT 'DAYS'")
                db.execSQL("ALTER TABLE tasks ADD COLUMN weekDays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN monthDays INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN isDisabled INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN targetDate INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS task_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        taskId INTEGER NOT NULL,
                        doneAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifyHour INTEGER NOT NULL DEFAULT -1")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifyAdvance TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN attachmentFileName TEXT DEFAULT NULL")
            }
        }

        // 12 → 14 en un seul saut, volontairement : pas de version 13 (règle du projet, cf.
        // 3.13 sautée). Room accepte les versions sautées tant qu'un chemin de migration existe.
        private val MIGRATION_12_14 = object : Migration(12, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS task_checklist_item (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        taskId INTEGER NOT NULL,
                        label TEXT NOT NULL,
                        isChecked INTEGER NOT NULL DEFAULT 0,
                        position INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent())
            }
        }

        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN recurrenceStartDay INTEGER DEFAULT NULL")
            }
        }

        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN alarmSnoozedUntil INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal fun migration16To17(
            legacyDays: Int, mode: Delivery = Delivery.NOTIFICATION,
            legacyHour: Int = 11, legacyAdvance: String = "J3"
        ) = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN archivedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN archiveAfterDays INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE tasks ADD COLUMN dateZone TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE tasks SET dateZone = ?", arrayOf(java.time.ZoneId.systemDefault().id))
                db.execSQL("ALTER TABLE tasks ADD COLUMN dueMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN delivery TEXT NOT NULL DEFAULT 'NOTIFICATION'")
                db.execSQL("ALTER TABLE tasks ADD COLUMN taskSound TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN taskVibrate INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN alarmMinutes INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN snoozeMinutes INTEGER")
                db.execSQL("UPDATE tasks SET delivery = ?", arrayOf(mode.name))
                db.execSQL("UPDATE tasks SET notifyHour = ? WHERE notifyHour = -1", arrayOf(legacyHour))
                db.execSQL("UPDATE tasks SET notifyAdvance = ? WHERE notifyAdvance = ''", arrayOf(legacyAdvance))
                if (legacyDays > 0) db.execSQL("UPDATE tasks SET archiveAfterDays = ? WHERE recurrenceType = 'ONE_SHOT'", arrayOf(legacyDays))
                db.execSQL("CREATE INDEX index_tasks_archivedAt ON tasks(archivedAt)")
                db.execSQL("CREATE INDEX index_task_checklist_item_taskId ON task_checklist_item(taskId)")
            }
        }

        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN inTrash INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN trashOnCompletion INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): TaskDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TaskDatabase::class.java,
                    "maintask_db"
                )
                    .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_14, MIGRATION_14_15, MIGRATION_15_16,
                        migration16To17(AppPreference.getRetentionDays(context),
                            com.pulsetask.app.notification.AlarmSettings.legacyMode(context),
                            com.pulsetask.app.notification.NotificationPreference.getHour(context),
                            com.pulsetask.app.notification.NotificationPreference.getAdvance(context)), MIGRATION_17_18)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
