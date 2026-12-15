// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.notification

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log

internal class AlarmPlayback(
    private val context: Context,
    private val options: AlarmOptions,
    private val title: String
) : AutoCloseable {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::focusChanged, handler)
        .build()
    private var vibrating: Vibrator? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var tts: TextToSpeech? = null
    private var speechReady = false
    private var speaking = false
    private var focused = false
    @Volatile private var closed = false
    private var volumeBefore: Int? = null
    private val repeatTone = Runnable { playTone() }
    private val repeatVoice = Runnable { speak() }
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:alarm")

    fun start(notificationSoundOnly: Boolean = false) {
        wakeLock.acquire(options.minutes * 60_000L + 1_000L)
        if (notificationSoundOnly) return
        if (options.vibrate) startVibration()
        focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!focused) return
        if (options.maximumVolume) runCatching {
            val stream = AudioManager.STREAM_ALARM
            if (!audio.isVolumeFixed) {
                val previous = audio.getStreamVolume(stream)
                audio.setStreamVolume(stream, audio.getStreamMaxVolume(stream), 0)
                volumeBefore = previous
            }
        }.onFailure { Log.w(TAG, "Unable to apply alarm volume", it) }
        loadTone(AlarmSettings.soundUri(context, options.sound), canFallBack = options.sound != AlarmSettings.PILLSOS)
        if (options.speakTitle) {
            tts = TextToSpeech(context) { status ->
                if (!closed) handler.post { onSpeechInitialized(status) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        } ?: return
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0L, 500L, 900L), 0)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                vibrator.vibrate(effect, attributes)
            }
            vibrating = vibrator
        }.onFailure { Log.w(TAG, "Unable to vibrate for alarm", it) }
    }

    private fun loadTone(uri: Uri, canFallBack: Boolean) {
        player?.release()
        val media = MediaPlayer()
        player = media
        prepared = false
        fun failed() {
            if (player !== media) return
            if (canFallBack) loadTone(AlarmSettings.bundledSound(context), canFallBack = false)
            else {
                player = null
                prepared = false
                media.release()
            }
        }
        try {
            media.setAudioAttributes(attributes)
            media.setDataSource(context, uri)
            media.setOnErrorListener { _, _, _ -> failed(); true }
            media.setOnPreparedListener {
                if (player === it) {
                    prepared = true
                    playTone()
                }
            }
            media.setOnCompletionListener { deferTone() }
            media.prepareAsync()
        } catch (error: Exception) {
            Log.w(TAG, "Unable to load alarm sound", error)
            failed()
        }
    }

    private fun playTone() {
        if (closed || !focused || !prepared || speaking) return
        player?.let { if (!it.isPlaying) it.start() }
    }

    private fun deferTone() {
        handler.removeCallbacks(repeatTone)
        handler.postDelayed(repeatTone, 3_000L)
    }

    private fun onSpeechInitialized(status: Int) {
        if (closed || status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return
        engine.setAudioAttributes(attributes)
        val locale = java.util.Locale.ENGLISH
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) return
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { if (!closed) handler.post { speechFinished() } }
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(utteranceId: String?) { onDone(utteranceId) }
        })
        speechReady = true
        handler.post(repeatVoice)
    }

    private fun speak() {
        if (!focused || closed || !speechReady) return
        if (keyguard.isKeyguardLocked && !options.speakWhileLocked) {
            handler.postDelayed(repeatVoice, 15_000L)
            return
        }
        speaking = true
        if (prepared) player?.let { if (it.isPlaying) it.pause() }
        if (tts?.speak(title, TextToSpeech.QUEUE_FLUSH, null, "task-title") != TextToSpeech.SUCCESS) {
            speechFinished()
        }
    }

    private fun speechFinished() {
        if (!speaking || closed) return
        speaking = false
        handler.removeCallbacks(repeatVoice)
        if (focused) {
            playTone()
            handler.postDelayed(repeatVoice, 15_000L)
        }
    }

    private fun focusChanged(change: Int) {
        if (closed) return
        focused = change == AudioManager.AUDIOFOCUS_GAIN
        handler.removeCallbacks(repeatTone)
        handler.removeCallbacks(repeatVoice)
        if (focused) {
            playTone()
            if (speechReady) handler.postDelayed(repeatVoice, 15_000L)
        } else {
            if (prepared) player?.let { if (it.isPlaying) it.pause() }
            speaking = false
            tts?.stop()
            if (change == AudioManager.AUDIOFOCUS_LOSS) restoreVolume()
        }
    }

    private fun restoreVolume() {
        val previous = volumeBefore ?: return
        volumeBefore = null
        runCatching {
            val stream = AudioManager.STREAM_ALARM
            if (audio.getStreamVolume(stream) == audio.getStreamMaxVolume(stream)) {
                audio.setStreamVolume(stream, previous, 0)
            }
        }.onFailure { Log.w(TAG, "Unable to restore alarm volume", it) }
    }

    override fun close() {
        closed = true
        vibrating?.cancel()
        vibrating = null
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        restoreVolume()
        audio.abandonAudioFocusRequest(focus)
        if (wakeLock.isHeld) wakeLock.release()
    }

    private companion object {
        const val TAG = "PulseTaskAlarmPlayback"
    }
}
