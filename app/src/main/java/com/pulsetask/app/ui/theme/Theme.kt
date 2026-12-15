// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.pulsetask.app.R

enum class AppTheme(val labelResId: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark),
    AMOLED(R.string.theme_amoled);

    fun isDark(systemIsDark: Boolean): Boolean =
        this == DARK || this == AMOLED || (this == SYSTEM && systemIsDark)

    internal fun palette(systemIsDark: Boolean) = when {
        this == AMOLED -> PulseTaskAmoled
        isDark(systemIsDark) -> PulseTaskDark
        else -> PulseTaskLight
    }

    companion object {
        fun fromStored(name: String?): AppTheme = when (name) {
            "LIGHT" -> LIGHT
            "DARK", "NUIT_ELECTRIQUE" -> DARK
            "AMOLED" -> AMOLED
            else -> SYSTEM
        }
    }
}

object PulseTaskLayout {
    val pagePadding = 20.dp
    val itemGap = 8.dp
    val sectionGap = 24.dp
    val contentWidth = 680.dp
}

private val pulseTaskShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun PulseTaskTheme(appTheme: AppTheme = AppTheme.SYSTEM, content: @Composable () -> Unit) {
    val systemIsDark = isSystemInDarkTheme()
    val dark = appTheme.isDark(systemIsDark)
    val palette = appTheme.palette(systemIsDark)
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        var ctx = view.context
        while (ctx is android.content.ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        (ctx as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    MaterialTheme(
        colorScheme = palette,
        typography = Typography,
        shapes = pulseTaskShapes,
    ) {
        Surface(Modifier.fillMaxSize(), color = palette.background, content = content)
    }
}
