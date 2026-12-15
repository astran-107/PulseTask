// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun type(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

val Typography = Typography(
    displayLarge = type(64, 72, FontWeight.Medium, -2.0),
    headlineLarge = type(34, 40, FontWeight.SemiBold, -0.9),
    headlineMedium = type(28, 34, FontWeight.SemiBold, -0.55),
    headlineSmall = type(23, 29, FontWeight.SemiBold, -0.35),
    titleLarge = type(21, 28, FontWeight.SemiBold, -0.3),
    titleMedium = type(16, 22, FontWeight.SemiBold),
    titleSmall = type(15, 21, FontWeight.SemiBold, 0.08),
    bodyLarge = type(16, 24, FontWeight.Normal),
    bodyMedium = type(14, 21, FontWeight.Normal, 0.1),
    bodySmall = type(12, 18, FontWeight.Normal, 0.15),
    labelLarge = type(14, 20, FontWeight.SemiBold, 0.1),
    labelMedium = type(12, 16, FontWeight.SemiBold, 0.16),
    labelSmall = type(11, 16, FontWeight.Medium, 0.18)
)
