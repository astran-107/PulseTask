// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import java.io.File

/** Règles de nommage et de résolution des fichiers de pièces jointes — pur Java/Kotlin (aucune
 *  dépendance Android), donc testable en JUnit. Sert de garde-fou contre le « Zip Slip » : un
 *  nom venant d'une sauvegarde (archive ou `backup.json`) ne doit jamais pouvoir désigner un
 *  fichier hors du dossier des pièces jointes. */
object AttachmentPaths {

    // Les noms générés par l'appli sont `<uuid>.jpg` ; on accepte un peu plus large (extensions,
    // tirets) mais JAMAIS de séparateur de chemin ni de nom commençant par un point.
    private val SAFE_NAME = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")

    fun isSafeName(name: String?): Boolean = name != null && SAFE_NAME.matches(name)

    /** Résout [name] dans [dir] et refuse tout ce qui sortirait de [dir] (`..`, séparateurs,
     *  chemin absolu, lien symbolique). Lève [IllegalArgumentException]. */
    fun resolveInside(dir: File, name: String): File {
        require(name.isNotEmpty() && name != "." && name != ".." && File(name).name == name) {
            "Nom de pièce jointe invalide : $name"
        }
        val file = File(dir, name)
        require(file.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            "Pièce jointe hors du dossier autorisé : $name"
        }
        return file
    }
}
