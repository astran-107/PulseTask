// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarHistoryTest {
    @Test fun historyIncludesFirstMidnightAndExcludesNextPeriod() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TaskDatabase::class.java).build()
        try {
            val dao = db.taskHistoryDao()
            for (time in listOf(99L, 100L, 199L, 200L)) {
                dao.insert(TaskHistory(taskId = 1, doneAt = time))
            }
            assertEquals(listOf(100L, 199L), dao.historyBetween(100L, 200L).first().map { it.doneAt })
        } finally {
            db.close()
        }
    }
}
