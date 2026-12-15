// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.pulsetask.app.R
import com.pulsetask.app.data.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AlarmService : Service() {
    internal data class Session(val token: Long, val task: Task, val body: String, val snoozeMinutes: Int)

    private val queue = ArrayDeque<Session>()
    private var playback: AlarmPlayback? = null
    private var sessionChannel = CHANNEL
    private val timeout = Runnable { finishCurrent(showReminder = true) }

    private val onSettingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == AlarmSettings.SNOOZE_MINUTES) {
            current.value?.let { active ->
                val updated = active.copy(snoozeMinutes = active.task.options.snoozeMinutes ?: AlarmSettings.snoozeMinutes(this))
                current.value = updated
                if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    try {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, notification(updated))
                    } catch (error: SecurityException) {
                        Log.i(TAG, "Notification access changed while updating the alarm", error)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AlarmSettings.preferences(this).registerOnSharedPreferenceChangeListener(onSettingsChanged)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskId = intent?.getIntExtra(NotificationActionReceiver.EXTRA_TASK_ID, -1) ?: -1
        val session = synchronized(pending) { pending.remove(taskId) }
        if (session != null && current.value?.task?.id != taskId && queue.none { it.task.id == taskId }) {
            queue.addLast(session)
        }
        if (current.value == null) {
            if (queue.isEmpty()) {
                startForeground(NOTIFICATION_ID, notification(null))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfResult(startId)
            } else {
                advance()
            }
        }
        return START_NOT_STICKY
    }

    private fun advance() {
        val next = queue.removeFirstOrNull()
        if (next == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            current.value = null
            stopSelf()
            return
        }

        val options = AlarmSettings.forTask(this, next.task)
        val session = next.copy(snoozeMinutes = next.task.options.snoozeMinutes ?: AlarmSettings.snoozeMinutes(this))
        // Android persists the shared DND channel configuration. Never seed it with one task's tone.
        sessionChannel = if (options.bypassDnd) AlarmDnd.channel(this, AlarmSettings.read(this)) else CHANNEL
        current.value = session
        startForeground(NOTIFICATION_ID, notification(session, options))
        val nextPlayback = AlarmPlayback(this, options, next.task.title)
        playback = nextPlayback
        try {
            nextPlayback.start(notificationSoundOnly = sessionChannel == AlarmDnd.CHANNEL)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Alarm playback could not start", error)
            nextPlayback.close()
            playback = null
        }
        main.postDelayed(timeout, if (next.task.id == AlarmPreview.TASK_ID) 30_000L else options.minutes * 60_000L)
    }

    private fun finishCurrent(showReminder: Boolean = false) {
        val finished = current.value
        main.removeCallbacks(timeout)
        playback?.close()
        playback = null
        current.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (showReminder && finished != null && finished.task.id != AlarmPreview.TASK_ID) {
            NotificationHelper.showNotification(this, finished.task.id, finished.task.title, finished.body, silent = true, alarmControls = true, snoozeMinutes = finished.snoozeMinutes)
        }
        advance()
    }

    private fun cancelTask(taskId: Int) {
        queue.removeAll { it.task.id == taskId }
        if (current.value?.task?.id == taskId) finishCurrent()
    }

    // Only the full-screen alarm intent needs this Android 15+ launch option.
    @Suppress("DEPRECATION") // Android 15 only has the original ALLOWED mode.
    private fun fullScreenLaunchOptions(): android.os.Bundle? {
        if (Build.VERSION.SDK_INT < 35) return null
        return ActivityOptions.makeBasic()
            .setPendingIntentCreatorBackgroundActivityStartMode(
                if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            ).toBundle()
    }

    private fun notification(session: Session?, fullScreenOptions: AlarmOptions? = null): Notification {
        val label = getString(R.string.alarm_active)
        val builder = NotificationCompat.Builder(this, sessionChannel)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setContentTitle(session?.task?.title ?: label)
            .setContentText(session?.body)
            .setPublicVersion(NotificationCompat.Builder(this, sessionChannel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(label)
                .apply {
                    if (session != null) {
                        addAlarmActions(this@AlarmService, session)
                    }
                }
                .build())
        if (session != null) {
            val screen = Intent(this, AlarmActivity::class.java).apply {
                data = "pulsetask://ringing/${session.token}".toUri()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_SESSION, session.token)
            }
            val open = PendingIntent.getActivity(this, 0, screen, PendingIntent.FLAG_IMMUTABLE)
            builder.setContentIntent(open).addAlarmActions(this, session)
            if (fullScreenOptions?.fullScreen == true) {
                val importance = getSystemService(NotificationManager::class.java)
                    .getNotificationChannel(sessionChannel)?.importance
                val permitted = AlarmSettings.canShowFullScreen(this)
                if (permitted && importance != null && importance >= NotificationManager.IMPORTANCE_HIGH) {
                    // This token is separate from the user-initiated notification tap.
                    val fullScreen = PendingIntent.getActivity(this, 1, screen,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT, fullScreenLaunchOptions())
                    builder.setFullScreenIntent(fullScreen, true)
                    Log.d(TAG, "Submitted full-screen alarm on channel $sessionChannel")
                } else {
                    Log.i(TAG, "Actionable alarm fallback: fullScreenAccess=$permitted channelImportance=$importance")
                }
            }
        }
        return builder.build()
    }

    private fun NotificationCompat.Builder.addAlarmActions(context: Context, session: Session) = apply {
        if (session.task.id != AlarmPreview.TASK_ID) {
            addAction(0, getString(R.string.notif_action_done),
                actionIntent(context, session, NotificationActionReceiver.ACTION_DONE))
            addAction(0, AlarmSettings.snoozeLabel(context, session.snoozeMinutes),
                actionIntent(context, session, NotificationActionReceiver.ACTION_ALARM_SNOOZE))
        }
        addAction(0, getString(R.string.alarm_stop), actionIntent(context, session, ACTION_STOP))
    }

    override fun onDestroy() {
        AlarmSettings.preferences(this).unregisterOnSharedPreferenceChangeListener(onSettingsChanged)
        main.removeCallbacks(timeout)
        playback?.close()
        playback = null
        if (instance === this) {
            instance = null
            current.value = null
        }
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL = "maintask_ringing"
        private const val TAG = "PulseTaskAlarm"
        private const val NOTIFICATION_ID = -103
        internal const val EXTRA_SESSION = "alarm_session"
        internal const val ACTION_STOP = "com.pulsetask.app.action.STOP_RINGING"
        private val main = Handler(Looper.getMainLooper())
        private val pending = mutableMapOf<Int, Session>()
        private val current = MutableStateFlow<Session?>(null)
        internal val active = current.asStateFlow()

        internal fun activeChannelId(): String = instance?.sessionChannel ?: CHANNEL
        private var instance: AlarmService? = null

        fun start(context: Context, task: Task, body: String): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            ensureChannel(context)
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
            val session = Session(SystemClock.elapsedRealtimeNanos(), task, body, task.options.snoozeMinutes ?: AlarmSettings.snoozeMinutes(context))
            synchronized(pending) {
                if (task.id in pending) return true
                pending[task.id] = session
            }
            return try {
                ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java)
                    .putExtra(NotificationActionReceiver.EXTRA_TASK_ID, task.id))
                true
            } catch (error: IllegalStateException) {
                synchronized(pending) { pending.remove(task.id) }
                Log.w(TAG, "Background playback start denied", error)
                false
            } catch (error: SecurityException) {
                synchronized(pending) { pending.remove(task.id) }
                Log.w(TAG, "Playback permission denied", error)
                false
            }
        }

        internal fun ensureChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.alarm_channel), NotificationManager.IMPORTANCE_HIGH)
                    .apply { setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_PRIVATE }
            )
        }

        fun cancel(taskId: Int) {
            synchronized(pending) { pending.remove(taskId) }
            main.post { instance?.cancelTask(taskId) }
        }

        // Notification actions and the lock-screen UI both run on the main thread.
        internal fun claim(taskId: Int, token: Long): Boolean {
            val session = current.value ?: return false
            if (session.task.id != taskId || session.token != token) return false
            instance?.finishCurrent() ?: return false
            return true
        }

        internal fun actionIntent(
            context: Context, session: Session, actionName: String, snoozeOverride: Int? = null
        ): PendingIntent {
            val intent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = actionName
                data = "pulsetask://ringing/${session.token}/${snoozeOverride ?: 0}".toUri()
                putExtra(NotificationActionReceiver.EXTRA_TASK_ID, session.task.id)
                putExtra(EXTRA_SESSION, session.token)
                putExtra(NotificationActionReceiver.EXTRA_SNOOZE_MINUTES, snoozeOverride ?: session.snoozeMinutes)
            }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
