// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.widget.PulseTaskWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Événements du système qui obligent à reprogrammer les rappels ([NotificationScheduler.resyncAll],
 * sans rien perdre), ainsi que le passage à minuit du widget et le rappel « Un jour », puis à
 * rafraîchir le widget (les « dans N jours » dépendent du jour local) :
 *  • changement de fuseau horaire (voyage) ou d'heure du téléphone ;
 *  • redémarrage du téléphone et mise à jour de l'appli : les alarmes n'y survivent pas ;
 *  • permission « alarmes exactes » accordée (Android 12) : les rappels repassent à l'heure pile.
 * Diffusions système protégées (seul le système peut les émettre) et exemptées des limites
 * d'Android 8 sur les récepteurs déclarés dans le manifeste.
 */
class TimeChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tasks = TaskDatabase.getInstance(appContext).taskDao().getAllTasksOnce()
                NotificationScheduler.resyncAll(appContext, tasks)
                MidnightScheduler.schedule(appContext)
                SomedayDigestScheduler.schedule(appContext)
                try { PulseTaskWidget().updateAll(appContext) } catch (_: Exception) {}
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (Android 12+), écrit en clair
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
    }
}
