// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import com.pulsetask.app.notification.NotificationHelper
import com.pulsetask.app.notification.Reminder
import com.pulsetask.app.notification.ReminderNotifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReminderDeliveryTest {
    @Test fun silentTaskPostsOnlyOneNotificationAndCanBeDismissed() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        assumeTrue(manager.areNotificationsEnabled())
        val dao = TaskDatabase.getInstance(context).taskDao()
        val task = Task(title = "PulseTask delivery test", intervalDays = 0, lastDoneAt = 0,
            iconKey = "", recurrenceType = "ONE_SHOT", targetDate = System.currentTimeMillis(),
            notifyAdvance = "J0", options = TaskOptions(delivery = Delivery.SILENT))
        val id = dao.insert(task).toInt()
        fun count() = manager.activeNotifications.count { it.id == id }
        try {
            NotificationHelper.createChannel(context)
            repeat(2) { ReminderNotifier.showTaskReminder(context, id, Reminder.Kind.DUE, 0) }
            withTimeout(5000) { while (count() == 0) delay(50) }
            assertEquals(1, count())
            NotificationHelper.dismiss(context, id)
            withTimeout(5000) { while (count() > 0) delay(50) }
        } finally {
            NotificationHelper.dismiss(context, id)
            dao.delete(task.copy(id = id))
        }
        Unit
    }
}
