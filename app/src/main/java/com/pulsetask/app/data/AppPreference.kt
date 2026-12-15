// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import androidx.core.content.edit
import android.content.Context

/**
 * Préférences applicatives diverses (hors thème et notifications, qui ont leur propre objet).
 * Même fichier SharedPreferences que le reste : "maintask_prefs".
 */
object AppPreference {

    private const val PREF_NAME = "maintask_prefs"
    private const val KEY_RETENTION       = "oneshot_retention_days"
    private const val KEY_LAST_EXPORT     = "last_export_at"
    private const val KEY_BANNER_HIDDEN   = "backup_banner_hidden_until"
    private const val KEY_COMPLETED_COUNT = "lifetime_completed_count"
    private const val KEY_COMPLETED_SINCE = "lifetime_completed_since"
    private const val KEY_SWIPE_ENABLED   = "swipe_enabled"
    private const val KEY_SOMEDAY_DIGEST  = "someday_digest_at"
    private const val KEY_SYSTEM_BACKUP   = "system_backup_enabled"
    private const val KEY_EDIT_SHORTCUT   = "edit_shortcut_uses"
    private const val KEY_RECENT_ICONS    = "recent_creation_icons"

    /** Nombre d'utilisations du raccourci « picto de catégorie → formulaire » au-delà duquel
     *  l'astuce de la page d'actions n'est plus affichée (3 : un toucher accidentel ne suffit pas). */
    const val EDIT_SHORTCUT_LEARNED = 3

    /** Valeur de rétention signifiant « ne jamais supprimer automatiquement ». */
    const val RETENTION_NEVER = -1

    private const val DAY_MS = 86_400_000L
    private const val REMINDER_DAYS = 60L   // délai avant de suggérer une sauvegarde
    private const val SNOOZE_DAYS   = 3L    // masquage du bandeau après un « ignorer »

    /** Nombre de jours de conservation d'une tâche ponctuelle terminée (défaut : 7). */
    fun getRetentionDays(context: Context): Int =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_RETENTION, 7)

    fun setRetentionDays(context: Context, days: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putInt(KEY_RETENTION, days) }
    }

    // ── Rappel de sauvegarde ────────────────────────────────────────────────

    /** Date du dernier export. Si aucun export connu, on amorce à « maintenant » :
     *  le compteur démarre au 1er lancement, donc pas de bandeau juste après l'installation. */
    fun getLastExportAt(context: Context): Long {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getLong(KEY_LAST_EXPORT, 0L)
        if (stored != 0L) return stored
        val now = System.currentTimeMillis()
        prefs.edit { putLong(KEY_LAST_EXPORT, now) }
        return now
    }

    /** À appeler après un export réussi : remet le compteur à zéro et lève le masquage. */
    fun setLastExportNow(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit {
            putLong(KEY_LAST_EXPORT, System.currentTimeMillis())
            putLong(KEY_BANNER_HIDDEN, 0L)
        }
    }

    /** « Ignorer » : masque le bandeau pendant [SNOOZE_DAYS] jours. */
    fun snoozeBackupBanner(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit {
            putLong(KEY_BANNER_HIDDEN, System.currentTimeMillis() + SNOOZE_DAYS * DAY_MS)
        }
    }

    fun shouldShowBackupReminder(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now < prefs.getLong(KEY_BANNER_HIDDEN, 0L)) return false
        return now - getLastExportAt(context) > REMINDER_DAYS * DAY_MS
    }

    // ── Compteur d'usage à vie ────────────────────────────────────────────────
    // Toutes réalisations confondues (récurrentes + ponctuelles), ne diminue jamais
    // sauf annulation d'une réalisation. Persiste même si les tâches/l'historique
    // correspondants sont ensuite supprimés — c'est un compteur d'usage, pas un total dérivé.

    fun getCompletedCount(context: Context): Int =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_COMPLETED_COUNT, 0)

    /** Date (epoch ms) de la toute première réalisation depuis la remise à zéro du compteur. 0 = aucune. */
    fun getCompletedSince(context: Context): Long =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_COMPLETED_SINCE, 0L)

    fun incrementCompletedCount(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val newValue = prefs.getInt(KEY_COMPLETED_COUNT, 0) + 1
        prefs.edit {
            putInt(KEY_COMPLETED_COUNT, newValue)
            // Pas juste "newValue == 1" : un compteur déjà > 0 avant l'ajout de ce champ
            // (v3.22.0 → v3.22.1) ne repasserait jamais par 0→1, donc plus jamais par ici.
            if (prefs.getLong(KEY_COMPLETED_SINCE, 0L) == 0L) {
                putLong(KEY_COMPLETED_SINCE, System.currentTimeMillis())
            }
        }
    }

    fun decrementCompletedCount(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val newValue = (prefs.getInt(KEY_COMPLETED_COUNT, 0) - 1).coerceAtLeast(0)
        prefs.edit {
            putInt(KEY_COMPLETED_COUNT, newValue)
            if (newValue == 0) putLong(KEY_COMPLETED_SINCE, 0L)
        }
    }

    /** Restauration depuis un export (remplace la valeur, ne l'additionne pas). */
    fun setCompletedCount(context: Context, count: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putInt(KEY_COMPLETED_COUNT, count) }
    }

    /** Restauration depuis un export. */
    fun setCompletedSince(context: Context, since: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putLong(KEY_COMPLETED_SINCE, since) }
    }

    // ── Glisser pour agir (swipe sur les tâches) ──────────────────────────────
    // Désactivé par défaut : trop facile de valider une tâche par accident (retour utilisateur).
    // Les boutons (coche / réveil) restent disponibles dans tous les cas.

    fun isSwipeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SWIPE_ENABLED, false)

    fun setSwipeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY_SWIPE_ENABLED, enabled) }
    }

    /** L'astuce « touchez l'icône pour modifier » est-elle encore utile ? */
    fun showEditShortcutTip(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_EDIT_SHORTCUT, 0) < EDIT_SHORTCUT_LEARNED

    /** Le raccourci picto → formulaire vient de servir (compteur plafonné). */
    fun countEditShortcutUse(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val uses = prefs.getInt(KEY_EDIT_SHORTCUT, 0)
        if (uses < EDIT_SHORTCUT_LEARNED) prefs.edit { putInt(KEY_EDIT_SHORTCUT, uses + 1) }
    }

    // ── Rangée « Fréquentes » du formulaire (cf. FrequentIcons) ───────────────

    /** Catégories des dernières tâches créées, la plus récente en dernier ; null si jamais enregistré. */
    fun getRecentCreationIcons(context: Context): List<String>? =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_ICONS, null)?.split(',')?.filter { it.isNotEmpty() }

    fun setRecentCreationIcons(context: Context, keys: List<String>) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_RECENT_ICONS, keys.joinToString(",")) }
    }

    // ── Sauvegarde Android (cloud) ───────────────────────────────────────────
    // Désactivée par défaut, y compris pour les installations existantes qui passent en 4.0 : tâches,
    // notes et photos ne quittent pas le téléphone tant que l'utilisateur ne l'active pas
    // (lu par PulseTaskBackupAgent au moment où Android lance une sauvegarde).
    fun isSystemBackupEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SYSTEM_BACKUP, false)

    fun setSystemBackupEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY_SYSTEM_BACKUP, enabled) }
    }

    // ── Rappel mensuel "Un jour" ───────────────────────────────────────────────
    // Même principe que le rappel de sauvegarde : le compteur démarre à "maintenant" au
    // premier appel, pas à epoch 0 — pas de digest juste après l'installation.

    fun getLastSomedayDigestAt(context: Context): Long {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getLong(KEY_SOMEDAY_DIGEST, 0L)
        if (stored != 0L) return stored
        val now = System.currentTimeMillis()
        prefs.edit { putLong(KEY_SOMEDAY_DIGEST, now) }
        return now
    }

    fun setLastSomedayDigestAt(context: Context, at: Long) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { putLong(KEY_SOMEDAY_DIGEST, at) }
    }
}
