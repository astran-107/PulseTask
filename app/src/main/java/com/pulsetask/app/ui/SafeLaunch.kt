// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.pulsetask.app.R

/** Lance une autre appli (appareil photo, galerie, choix d'un fichier) sans planter si aucune ne
 *  peut répondre — appli photo désactivée, appareil sans gestionnaire de fichiers… : un message
 *  s'affiche à la place (avant : ActivityNotFoundException, l'appli se fermait). Renvoie `false`
 *  si rien n'a été lancé. */
fun <I> ActivityResultLauncher<I>.launchOrToast(context: Context, input: I): Boolean =
    try {
        launch(input)
        true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.toast_no_app), Toast.LENGTH_SHORT).show()
        false
    }
