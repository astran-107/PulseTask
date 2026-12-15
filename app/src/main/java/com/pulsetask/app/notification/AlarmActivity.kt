// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import androidx.core.graphics.drawable.toDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.pulsetask.app.R
import com.pulsetask.app.withEnglishResources
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.ui.AlarmSnoozeDialog
import com.pulsetask.app.ui.theme.PulseTaskTheme
import com.pulsetask.app.ui.theme.ThemePreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

class AlarmActivity : ComponentActivity() {
    private var locked by mutableStateOf(true)
    private var requestedToken by mutableLongStateOf(0L)
    private var windowOptions by mutableStateOf<AlarmOptions?>(null)
    private val lockEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            locked = intent.action == Intent.ACTION_SCREEN_OFF || isLocked()
        }
    }

    private fun isLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withEnglishResources())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val savedTheme = ThemePreference.get(this)
        super.onCreate(savedInstanceState)
        val systemIsDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val alarmBackground = savedTheme.palette(systemIsDark).background.toArgb().toDrawable()
        window.setBackgroundDrawable(alarmBackground)
        requestedToken = intent.getLongExtra(AlarmService.EXTRA_SESSION, 0L)
        if (AlarmService.active.value?.token != requestedToken) {
            finish()
            return
        }
        configureAlarmWindow()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        locked = isLocked()
        ContextCompat.registerReceiver(this, lockEvents, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }, ContextCompat.RECEIVER_EXPORTED)

        lifecycleScope.launch {
            AlarmService.active.collect { if (it?.token != requestedToken) finish() }
        }

        setContent {
            val theme by remember { ThemePreference.flow(this) }
                .collectAsStateWithLifecycle(initialValue = savedTheme)
            val backgroundColor = theme.palette(isSystemInDarkTheme()).background.toArgb()
            SideEffect { alarmBackground.color = backgroundColor }
            val options = windowOptions ?: return@setContent
            val session by AlarmService.active.collectAsStateWithLifecycle()
            val active = session?.takeIf { it.token == requestedToken }
            if (active != null) {
                var submitted by remember(active.token) { mutableStateOf(false) }
                var alternateSnooze by remember(active.token) { mutableStateOf(false) }
                fun submit(action: String, minutes: Int? = null) {
                    if (submitted) return
                    submitted = true
                    runCatching { AlarmService.actionIntent(this@AlarmActivity, active, action, minutes).send() }
                        .onFailure { submitted = false }
                }

                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        now = System.currentTimeMillis()
                        delay(60_000L - Math.floorMod(now, 60_000L))
                    }
                }
                val time = remember(now) { DateFormat.getTimeFormat(this).format(Date(now)) }
                val systemAllowsDetails = locked && mayShowDetailsWhileLocked()
                val revealName = !locked || (systemAllowsDetails && options.showNameOnLockScreen)
                val revealNote = !locked || (systemAllowsDetails && options.showNoteOnLockScreen)
                val isPreview = active.task.id == AlarmPreview.TASK_ID
                val primaryAction = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                PulseTaskTheme(theme) {
                    if (alternateSnooze) {
                        AlarmSnoozeDialog(active.snoozeMinutes, ringing = true, onDismiss = { alternateSnooze = false }) {
                            alternateSnooze = false
                            submit(NotificationActionReceiver.ACTION_ALARM_SNOOZE, it)
                        }
                    }
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.widthIn(max = 440.dp).fillMaxSize().safeDrawingPadding()
                                .verticalScroll(rememberScrollState()).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                        ) {
                            Image(painterResource(R.drawable.ic_app_logo), null, Modifier.size(64.dp))
                            Text(time, style = MaterialTheme.typography.displayLarge,
                                color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                            Text(
                                if (revealName) active.task.title else stringResource(R.string.alarm_active),
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center
                            )
                            if (revealNote && active.task.note.isNotBlank()) {
                                Text(active.task.note, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center)
                            }
                            if (!isPreview) {
                                Button(
                                    onClick = { submit(NotificationActionReceiver.ACTION_ALARM_SNOOZE) },
                                    enabled = !submitted,
                                    modifier = primaryAction,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                ) { Text(AlarmSettings.snoozeLabel(this@AlarmActivity, active.snoozeMinutes)) }
                                FilledTonalButton(
                                    onClick = { submit(NotificationActionReceiver.ACTION_DONE) },
                                    enabled = !submitted,
                                    modifier = primaryAction
                                ) { Text(stringResource(R.string.notif_action_done)) }
                            }
                            FilledTonalButton(
                                onClick = { submit(AlarmService.ACTION_STOP) },
                                enabled = !submitted,
                                modifier = primaryAction
                            ) { Text(stringResource(R.string.alarm_stop)) }
                            if (!isPreview) {
                                TextButton(onClick = { alternateSnooze = true }, enabled = !submitted) {
                                    Text(stringResource(R.string.alarm_custom_snooze))
                                }
                                TextButton(
                                    onClick = { submit(NotificationActionReceiver.ACTION_SNOOZE) },
                                    enabled = !submitted
                                ) { Text(stringResource(R.string.notif_action_snooze)) }
                            }
                            if (!isPreview && DateLogic.atHour(now, 18) > now) {
                                TextButton(
                                    onClick = { submit(NotificationActionReceiver.ACTION_LATER) },
                                    enabled = !submitted
                                ) { Text(stringResource(R.string.notif_action_later)) }
                            }
                        }
                      }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val token = intent.getLongExtra(AlarmService.EXTRA_SESSION, 0L)
        if (AlarmService.active.value?.token != token) return
        setIntent(intent)
        configureAlarmWindow()
        requestedToken = token
    }

    @Suppress("DEPRECATION")
    private fun configureAlarmWindow() {
        val options = AlarmSettings.read(this)
        windowOptions = options
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(options.wakeScreen)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            window.setFlags(if (options.wakeScreen) WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON else 0,
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val privacy = WindowManager.LayoutParams.FLAG_SECURE
        val keepAwake = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        window.setFlags(if (AlarmService.active.value?.task?.id == AlarmPreview.TASK_ID) 0 else privacy, privacy)
        window.setFlags(if (options.keepScreenOn) keepAwake else 0, keepAwake)
    }

    private fun mayShowDetailsWhileLocked(): Boolean {
        // Some Android builds do not expose these policy values. Keep the generic title there.
        val manager = getSystemService(NotificationManager::class.java)
        return runCatching {
            manager.getNotificationChannel(AlarmService.activeChannelId())?.lockscreenVisibility != Notification.VISIBILITY_SECRET &&
                Settings.Secure.getInt(contentResolver, "lock_screen_show_notifications", 0) == 1 &&
                Settings.Secure.getInt(contentResolver, "lock_screen_allow_private_notifications", 0) == 1
        }.getOrDefault(false)
    }

    override fun onResume() {
        super.onResume()
        locked = isLocked()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(lockEvents) }
        super.onDestroy()
    }
}
