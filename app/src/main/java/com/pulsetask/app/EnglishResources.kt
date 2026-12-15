// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

internal fun Context.withEnglishResources(): Context =
    createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
