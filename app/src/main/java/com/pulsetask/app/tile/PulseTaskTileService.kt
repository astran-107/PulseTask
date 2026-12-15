// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.pulsetask.app.MainActivity
import com.pulsetask.app.OPEN_TODAY_EXTRA
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.data.daysRemainingAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PulseTaskTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        updateTile()
    }

    // Lint signale la variante Intent dépréciée, mais elle n'est appelée que sous Android 14
    // (garde UPSIDE_DOWN_CAKE ci-dessous), là où la variante PendingIntent n'existe pas.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        // S'il y a des tâches en retard ou du jour, l'appli s'ouvre sur le filtre « Aujourd'hui »
        // (décidé côté appli, avec la même règle que le décompte ci-dessous).
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(OPEN_TODAY_EXTRA, true)
        }
        // La variante PendingIntent n'existe qu'à partir d'Android 14 (API 34) : l'appeler sous
        // Android 13 plantait (NoSuchMethodError). À l'inverse, la variante Intent lève
        // UnsupportedOperationException dès Android 14 pour une appli qui cible l'API 34+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun updateTile() {
        scope.launch {
            val (overdueCount, todayCount) = withContext(Dispatchers.IO) {
                // Même règle que la puce « Aujourd'hui » de la liste (TaskRules.isDueToday)
                val now = System.currentTimeMillis()
                val due = TaskDatabase.getInstance(this@PulseTaskTileService)
                    .taskDao().getAllTasksOnce()
                    .filter { TaskRules.isDueToday(it, now) }
                val overdue = due.count { it.daysRemainingAt(now) < 0 }
                overdue to due.size - overdue
            }
            val tile = qsTile ?: return@launch
            tile.state = if (overdueCount + todayCount > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = getString(com.pulsetask.app.R.string.app_name)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = when {
                    overdueCount > 0 && todayCount > 0 ->
                        getString(
                            com.pulsetask.app.R.string.tile_overdue_today,
                            resources.getQuantityString(com.pulsetask.app.R.plurals.tile_overdue, overdueCount, overdueCount),
                            resources.getQuantityString(com.pulsetask.app.R.plurals.tile_today, todayCount, todayCount)
                        )
                    overdueCount > 0 ->
                        resources.getQuantityString(com.pulsetask.app.R.plurals.tile_overdue, overdueCount, overdueCount)
                    todayCount > 0 ->
                        resources.getQuantityString(com.pulsetask.app.R.plurals.tile_today, todayCount, todayCount)
                    else ->
                        getString(com.pulsetask.app.R.string.tile_up_to_date)
                }
            }
            tile.updateTile()
        }
    }
}
