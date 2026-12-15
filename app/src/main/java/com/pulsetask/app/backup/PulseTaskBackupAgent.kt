// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.Build
import android.os.ParcelFileDescriptor
import com.pulsetask.app.data.AppPreference

/**
 * Sauvegarde Android (« Auto Backup ») soumise au réglage de l'utilisateur (Réglages ▸ Sauvegarde).
 * `android:allowBackup` est STATIQUE (manifeste) : seul un agent peut décider au moment où Android
 * lance la sauvegarde. Désactivée (par défaut) : rien n'est envoyé vers la sauvegarde du téléphone
 * (en général le compte Google). Activée : comportement standard d'Auto Backup (base, réglages,
 * photos ; jamais `cache/` ni `no_backup/`, où sont les rappels WorkManager).
 * Le transfert direct d'un téléphone à l'autre (câble ou Wi-Fi, au changement de téléphone) reste
 * permis dans tous les cas : rien ne passe par un serveur ([BackupPolicy]).
 * Déclaré avec `android:fullBackupOnly="true"` : seule la sauvegarde complète est utilisée, la
 * sauvegarde clé/valeur ([onBackup]/[onRestore]) ne sert pas.
 */
class PulseTaskBackupAgent : BackupAgent() {

    override fun onFullBackup(data: FullBackupDataOutput) {
        val deviceTransfer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            (data.transportFlags and FLAG_DEVICE_TO_DEVICE_TRANSFER) != 0
        if (BackupPolicy.shouldBackUp(AppPreference.isSystemBackupEnabled(this), deviceTransfer)) {
            super.onFullBackup(data)
        }
        // Sinon : rien n'est écrit, la sauvegarde de PulseTask est vide.
    }

    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) {}

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) {}
}

/** Règle pure (testée en JUnit) : sauvegarde si l'utilisateur l'a activée, ou s'il s'agit d'un
 *  transfert direct vers un nouveau téléphone (aucun serveur). */
object BackupPolicy {
    fun shouldBackUp(enabledByUser: Boolean, deviceToDeviceTransfer: Boolean): Boolean =
        enabledByUser || deviceToDeviceTransfer
}
