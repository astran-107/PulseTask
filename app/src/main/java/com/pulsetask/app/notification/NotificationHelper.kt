// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import com.pulsetask.app.MainActivity
import com.pulsetask.app.OPEN_TODAY_EXTRA
import com.pulsetask.app.R

object NotificationHelper {

    private fun post(context: Context, id: Int, builder: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) return
        try {
            context.getSystemService(NotificationManager::class.java).notify(id, builder.build())
        } catch (error: SecurityException) {
            Log.w("PulseTask", "Notification permission changed before delivery", error)
        }
    }

    const val CHANNEL_ID = "maintask_reminders"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(com.pulsetask.app.R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(com.pulsetask.app.R.string.notification_channel_description)
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    // Ouvrir l'appli depuis une notification RÉUTILISE l'activité existante (onNewIntent) au lieu de
    // la recréer : avant, FLAG_ACTIVITY_CLEAR_TASK détruisait tout (écran en cours, formulaire non
    // enregistré, « Annuler » en attente). L'activité est en launchMode singleTop.
    private const val OPEN_APP_FLAGS =
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP

    fun showNotification(
        context: Context, taskId: Int, title: String, body: String,
        silent: Boolean = false, alarmControls: Boolean = false,
        snoozeMinutes: Int = AlarmSettings.snoozeMinutes(context)
    ) {
        createChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = OPEN_APP_FLAGS
            putExtra("task_id", taskId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, taskId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val donePending = PendingIntent.getBroadcast(
            context, taskId * 10 + 1,
            Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_DONE
                putExtra(NotificationActionReceiver.EXTRA_TASK_ID, taskId)
            },
            flags
        )
        val snoozePending = PendingIntent.getBroadcast(
            context, taskId * 10 + 2,
            Intent(context, NotificationActionReceiver::class.java).apply {
                action = if (alarmControls) NotificationActionReceiver.ACTION_ALARM_SNOOZE
                    else NotificationActionReceiver.ACTION_SNOOZE
                putExtra(NotificationActionReceiver.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(NotificationActionReceiver.EXTRA_TASK_ID, taskId)
            },
            flags
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(silent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, context.getString(R.string.notif_action_done), donePending)
            .addAction(0, if (alarmControls) AlarmSettings.snoozeLabel(context, snoozeMinutes)
                else context.getString(R.string.notif_action_snooze), snoozePending)
        if (alarmControls) {
            val stop = Intent(context, NotificationActionReceiver::class.java).apply {
                action = AlarmService.ACTION_STOP
                putExtra(NotificationActionReceiver.EXTRA_TASK_ID, taskId)
            }
            builder.addAction(0, context.getString(R.string.alarm_stop),
                PendingIntent.getBroadcast(context, taskId, stop, flags))
        }

        // « Plus tard (18h) » seulement si on est encore assez tôt pour que ça ait un sens.
        val currentHour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (!alarmControls && currentHour <= 15) {
            val laterPending = PendingIntent.getBroadcast(
                context, taskId * 10 + 3,
                Intent(context, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_LATER
                    putExtra(NotificationActionReceiver.EXTRA_TASK_ID, taskId)
                },
                flags
            )
            builder.addAction(0, context.getString(R.string.notif_action_later), laterPending)
        }

        post(context, taskId, builder)
    }

    /** Retire la notification déjà affichée pour cette tâche (id de notification = id de la tâche).
     *  Une action faite dans l'appli (Fait, Passer, Reporter, Supprimer, Pause, nouvelle échéance)
     *  rend la notification caduque : avant, seuls ses propres boutons la retiraient. */
    fun dismiss(context: Context, taskId: Int) {
        AlarmService.cancel(taskId)
        context.getSystemService(NotificationManager::class.java)?.cancel(taskId)
    }

    // ID fixe, hors de la plage des vrais ids de tâches (Room autoGenerate démarre à 1),
    // pour ne jamais entrer en collision avec une notif de tâche réelle.
    private const val SOMEDAY_DIGEST_ID = -100

    /** Rappel mensuel : pas une tâche précise, donc pas de boutons Fait/Reporter — juste un
     *  tap qui ouvre la liste, avec l'extra [OPEN_SOMEDAY_EXTRA] pour dérouler jusqu'à "Un jour". */
    fun showSomedayDigest(context: Context, count: Int) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = OPEN_APP_FLAGS
            putExtra(OPEN_SOMEDAY_EXTRA, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, SOMEDAY_DIGEST_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_someday_digest_title))
            .setContentText(context.resources.getQuantityString(R.plurals.notification_someday_digest_body, count, count))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        post(context, SOMEDAY_DIGEST_ID, builder)
    }

    const val OPEN_SOMEDAY_EXTRA = "open_someday"

    // ID fixe du résumé des retards, lui aussi hors de la plage des vrais ids de tâches.
    private const val OVERDUE_SUMMARY_ID = -101

    /** Résumé des retards, quand il y en a trop pour une notification par tâche : « 5 tâches en
     *  retard », les titres dessous ; un tap ouvre la liste sur le filtre « Aujourd'hui ». */
    fun showOverdueSummary(context: Context, titles: List<String>, silent: Boolean = false) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = OPEN_APP_FLAGS
            putExtra(OPEN_TODAY_EXTRA, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, OVERDUE_SUMMARY_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val list = titles.joinToString(", ")
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSilent(silent)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.resources.getQuantityString(R.plurals.notification_overdue_summary_title, titles.size, titles.size))
            .setContentText(list)
            .setStyle(NotificationCompat.BigTextStyle().bigText(list))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        post(context, OVERDUE_SUMMARY_ID, builder)
    }

    fun dismissOverdueSummary(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(OVERDUE_SUMMARY_ID)
    }
}
