// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui.theme

import androidx.core.content.edit
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

object ThemePreference {
    const val PREF_NAME = "maintask_prefs"
    private const val KEY_THEME = "app_theme"

    fun get(context: Context): AppTheme {
        val name = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, AppTheme.SYSTEM.name)
        return AppTheme.fromStored(name)
    }

    fun set(context: Context, theme: AppTheme) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_THEME, theme.name) }
    }

    /** Thème courant, puis chaque changement (utilisé par le widget, qui le suit en direct). */
    fun flow(context: Context): Flow<AppTheme> = callbackFlow {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_THEME) trySend(get(context))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(get(context))
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
