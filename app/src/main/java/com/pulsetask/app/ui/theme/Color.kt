// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal val MidnightNavy = Color(0xFF101C30)
internal val ChampagneGold = Color(0xFFD8BD83)
internal val SoftChampagne = Color(0xFFE8D3A5)

internal val PulseTaskLight = lightColorScheme(
    primary = Color(0xFF233F63), onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE8F4), onPrimaryContainer = MidnightNavy,
    secondary = Color(0xFF526479), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EDF3), onSecondaryContainer = MidnightNavy,
    tertiary = Color(0xFF6D5527), onTertiary = Color.White,
    tertiaryContainer = SoftChampagne, onTertiaryContainer = Color(0xFF382A11),
    background = Color(0xFFF7F8FB), onBackground = MidnightNavy,
    surface = Color.White, onSurface = MidnightNavy,
    surfaceVariant = Color(0xFFE7ECF2), onSurfaceVariant = Color(0xFF405165),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEEF1F5), surfaceContainerHigh = Color(0xFFE8EDF3),
    surfaceContainerHighest = Color(0xFFDEE6EF),
    inverseSurface = MidnightNavy, inverseOnSurface = Color.White,
    outline = Color(0xFF657386), outlineVariant = Color(0xFFC9D2DF)
)

internal val PulseTaskDark = darkColorScheme(
    primary = Color(0xFFBDCEE8), onPrimary = Color(0xFF12213A),
    primaryContainer = Color(0xFF30476A), onPrimaryContainer = Color(0xFFE7EFFA),
    secondary = Color(0xFFC1CDDD), onSecondary = Color(0xFF202B3A),
    secondaryContainer = Color(0xFF28394E), onSecondaryContainer = Color(0xFFDDE7F4),
    tertiary = ChampagneGold, onTertiary = Color(0xFF3A2D13),
    tertiaryContainer = Color(0xFF43361C), onTertiaryContainer = SoftChampagne,
    background = MidnightNavy, onBackground = Color(0xFFF4F6FA),
    surface = Color(0xFF172941), onSurface = Color(0xFFF4F6FA),
    surfaceVariant = Color(0xFF202B3A), onSurfaceVariant = Color(0xFFC1CDDD),
    surfaceContainerLowest = Color(0xFF111D30), surfaceContainerLow = Color(0xFF18263A),
    surfaceContainer = Color(0xFF202F44), surfaceContainerHigh = Color(0xFF28394F),
    surfaceContainerHighest = Color(0xFF33435A),
    inverseSurface = Color(0xFFE6EDF7), inverseOnSurface = MidnightNavy,
    outline = Color(0xFF899AAF), outlineVariant = Color(0xFF415268)
)

internal val PulseTaskAmoled = PulseTaskDark.copy(
    background = Color.Black, surface = Color(0xFF0B0D11),
    onBackground = Color.White, onSurface = Color.White,
    surfaceVariant = Color(0xFF141920),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0C10),
    surfaceContainer = Color(0xFF101318), surfaceContainerHigh = Color(0xFF161A21),
    surfaceContainerHighest = Color(0xFF1F242D), outlineVariant = Color(0xFF323943)
)
