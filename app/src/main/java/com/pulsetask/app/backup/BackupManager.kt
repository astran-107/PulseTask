// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.backup

import com.pulsetask.app.data.AttachmentPaths
import com.pulsetask.app.data.ChecklistItem
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskHistory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Réglages de l'app embarqués dans la sauvegarde (depuis VERSION 9). */
data class BackupSettings(
    val theme: String,
    val notifyHour: Int,
    val notifyAdvance: String,
    val retentionDays: Int,
    // depuis VERSION 10 — compteur d'usage à vie. null si absent d'un export antérieur :
    // on ne doit PAS écraser le compteur du téléphone avec 0 dans ce cas (cf. importTasks).
    val completedCount: Int? = null,
    // depuis VERSION 10 — date (epoch ms) de la première réalisation. Même règle de nullabilité.
    val completedSince: Long? = null,
    val alarmSound: String? = null,
    val alarmVibrate: Boolean? = null,
    val alarmMinutes: Int? = null,
    val alarmSnooze: Int? = null,
    val trashDays: Int? = null
)

data class BackupData(
    val tasks: List<Task>,            // task.id = original export ID (0 si pré-v6)
    val history: List<TaskHistory>,   // taskId = original export task ID
    val settings: BackupSettings? = null,  // null si export antérieur à la v9
    val checklist: List<ChecklistItem> = emptyList()   // taskId = original export task ID ; vide si export antérieur à la v12
)

/** Fichier de sauvegarde illisible, corrompu ou dangereux (archive sans `backup.json`, pièce jointe
 *  démesurée…). Rien n'a été modifié quand elle est levée. */
class InvalidBackupException(message: String) : Exception(message)

/** Sauvegarde produite par une version plus récente de l'appli que celle-ci. */
class UnsupportedBackupVersionException(val version: Int) :
    Exception("Format de sauvegarde non supporté (version $version)")

/** Fichier de sauvegarde choisi par l'utilisateur, copié dans le cache de l'appli (jamais chargé
 *  en mémoire) et validé, en attente de sa confirmation. [archive] doit être supprimé à la fin
 *  (import fait ou annulé). */
data class ImportPreview(val archive: File, val taskCount: Int)

/** Résultat de [BackupManager.extractAttachments] : [created] = fichiers qui n'existaient pas avant
 *  (à supprimer si la suite de l'import échoue — les fichiers déjà présents ne sont jamais touchés
 *  par un retour arrière). */
data class ExtractResult(val extracted: Set<String>, val created: List<File>)

object BackupManager {

    private const val VERSION = 16
    private const val ZIP_ENTRY_JSON = "backup.json"
    private const val ZIP_ENTRY_ATTACHMENTS_DIR = "attachments/"

    // Limites (une sauvegarde hostile ou corrompue ne doit pas pouvoir saturer le stockage ni la
    // mémoire). Larges pour un usage réel : une photo d'appareil fait quelques Mo.
    const val MAX_JSON_BYTES: Long = 20L * 1024 * 1024
    const val MAX_ATTACHMENT_BYTES: Long = 50L * 1024 * 1024
    const val MAX_TOTAL_ATTACHMENT_BYTES: Long = 500L * 1024 * 1024
    const val MAX_ARCHIVE_BYTES: Long = 1024L * 1024 * 1024

    fun exportToJson(
        tasks: List<Task>,
        history: List<TaskHistory>,
        settings: BackupSettings? = null,
        checklist: List<ChecklistItem> = emptyList()
    ): String {
        val tasksArray = JSONArray()
        tasks.forEach { task ->
            tasksArray.put(JSONObject().apply {
                put("id",            task.id)
                put("title",         task.title)
                put("intervalDays",  task.intervalDays)
                put("lastDoneAt",    task.lastDoneAt)
                put("iconKey",       task.iconKey)
                put("snoozedUntil",  task.snoozedUntil)
                put("note",          task.note)
                put("recurrenceType",task.recurrenceType)
                task.recurrenceStartDay?.let { put("recurrenceStartDay", it) }
                put("weekDays",      task.weekDays)
                put("monthDays",     task.monthDays)
                put("isDisabled",    task.isDisabled)
                put("targetDate",    task.targetDate)
                put("notifyHour",    task.notifyHour)
                put("notifyAdvance", task.notifyAdvance)
                put("dateZone", task.dateZone)
                put("options", task.options.json())
                put("archivedAt", task.archivedAt)
                put("inTrash", task.inTrash)
                put("alarmSnoozedUntil", task.alarmSnoozedUntil)
                task.attachmentFileName?.let { put("attachmentFileName", it) }
            })
        }
        val historyArray = JSONArray()
        history.forEach { entry ->
            historyArray.put(JSONObject().apply {
                put("taskId", entry.taskId)
                put("doneAt", entry.doneAt)
            })
        }
        val checklistArray = JSONArray()
        checklist.forEach { item ->
            checklistArray.put(JSONObject().apply {
                put("taskId",    item.taskId)
                put("label",     item.label)
                put("isChecked", item.isChecked)
                put("position",  item.position)
            })
        }
        return JSONObject().apply {
            put("version", VERSION)
            put("tasks", tasksArray)
            put("history", historyArray)
            put("checklist", checklistArray)
            settings?.let { s ->
                put("settings", JSONObject().apply {
                    put("theme",         s.theme)
                    put("tone", s.alarmSound)
                    put("vibrate", s.alarmVibrate)
                    put("duration", s.alarmMinutes)
                    put("snooze", s.alarmSnooze)
                    put("notifyHour",    s.notifyHour)
                    s.trashDays?.let { put("trashDays", it) }
                    put("notifyAdvance", s.notifyAdvance)
                    put("retentionDays", s.retentionDays)
                    s.completedCount?.let { put("completedCount", it) }
                    s.completedSince?.let { put("completedSince", it) }
                })
            }
        }.toString(2)
    }

    fun importFromJson(json: String, legacyMode: com.pulsetask.app.data.Delivery = com.pulsetask.app.data.Delivery.NOTIFICATION): BackupData {
        val root = JSONObject(json)
        val version = root.optInt("version", 1)
        if (version > VERSION) {
            throw UnsupportedBackupVersionException(version)
        }
        val tasksArray = root.getJSONArray("tasks")
        val tasks = (0 until tasksArray.length()).map { i ->
            tasksArray.getJSONObject(i).let { obj ->
                Task(
                    id             = obj.optInt("id", 0),
                    title          = obj.getString("title"),
                    intervalDays   = obj.getInt("intervalDays"),
                    lastDoneAt     = obj.getLong("lastDoneAt"),
                    iconKey        = obj.getString("iconKey"),
                    snoozedUntil   = obj.optLong("snoozedUntil", 0L),
                    note           = obj.optString("note", ""),
                    recurrenceType = obj.optString("recurrenceType", "DAYS"),
                    recurrenceStartDay = com.pulsetask.app.data.AnchoredRecurrence.readStartDay(
                        obj.optLong("recurrenceStartDay", Long.MIN_VALUE)
                    ).takeUnless { obj.optString("recurrenceType") == "ONE_SHOT" },
                    weekDays       = obj.optInt("weekDays", 0),
                    monthDays      = obj.optInt("monthDays", 0),
                    isDisabled     = obj.optBoolean("isDisabled", false),
                    targetDate     = obj.optLong("targetDate", 0L),
                    notifyHour     = obj.optInt("notifyHour", -1),
                    notifyAdvance  = obj.optString("notifyAdvance", ""),
                    dateZone = obj.optString("dateZone", if (version < 14) java.time.ZoneId.systemDefault().id else ""),
                    options = if (version >= 14) com.pulsetask.app.data.TaskOptions.read(obj.optJSONObject("options"))
                        else com.pulsetask.app.data.TaskOptions(archiveAfterDays =
                            (root.optJSONObject("settings")?.optInt("retentionDays", 7) ?: 7).takeIf { it > 0 } ?: -1,
                            delivery = legacyMode),
                    inTrash = version >= 15 && obj.optBoolean("inTrash") && obj.optLong("archivedAt") > 0,
                    archivedAt = obj.optLong("archivedAt").takeIf { version >= 14 && it > 0 &&
                        ((version >= 15 && obj.optBoolean("inTrash")) ||
                        (obj.optString("recurrenceType") == "ONE_SHOT" && obj.optLong("lastDoneAt") > 0)) } ?: 0L,
                    alarmSnoozedUntil = obj.optLong("alarmSnoozedUntil").takeIf { version >= 14 && it > System.currentTimeMillis() } ?: 0L,
                    // Nom venant d'un fichier potentiellement hostile : s'il n'est pas un nom simple, on
                    // l'ignore (la tâche est importée sans photo) — il finirait sinon dans File(dir, nom).
                    attachmentFileName = if (obj.has("attachmentFileName"))
                        obj.getString("attachmentFileName").takeIf { AttachmentPaths.isSafeName(it) }
                    else null
                )
            }
        }
        val historyArray = root.optJSONArray("history")
        val history = if (historyArray != null) {
            (0 until historyArray.length()).map { i ->
                historyArray.getJSONObject(i).let { obj ->
                    TaskHistory(
                        taskId = obj.getInt("taskId"),
                        doneAt = obj.getLong("doneAt")
                    )
                }
            }
        } else emptyList()

        val settings = root.optJSONObject("settings")?.let { obj ->
            val defaults = com.pulsetask.app.data.TaskOptions.read(obj.takeIf { version >= 14 })
            BackupSettings(
                alarmSound = defaults.taskSound,
                alarmVibrate = defaults.taskVibrate,
                alarmMinutes = defaults.alarmMinutes,
                alarmSnooze = defaults.snoozeMinutes,
                trashDays = obj.optInt("trashDays", -1).takeIf { version >= 15 && it >= 0 },
                theme          = obj.optString("theme", ""),
                notifyHour     = obj.optInt("notifyHour", 11),
                notifyAdvance  = obj.optString("notifyAdvance", "J3"),
                retentionDays  = obj.optInt("retentionDays", 7),
                completedCount = if (obj.has("completedCount")) obj.getInt("completedCount") else null,
                completedSince = if (obj.has("completedSince")) obj.getLong("completedSince") else null
            )
        }

        val checklistArray = root.optJSONArray("checklist")
        val checklist = if (checklistArray != null) {
            (0 until checklistArray.length()).map { i ->
                checklistArray.getJSONObject(i).let { obj ->
                    ChecklistItem(
                        taskId    = obj.getInt("taskId"),
                        label     = obj.getString("label"),
                        isChecked = obj.optBoolean("isChecked", false),
                        position  = obj.optInt("position", 0)
                    )
                }
            }
        } else emptyList()

        return BackupData(tasks, history, settings, checklist)
    }

    /** Écrit une archive zip (JSON + fichiers) dans [out] — export "un seul fichier" côté
     *  utilisateur (même flux SAF `CreateDocument` qu'avant), mais qui embarque maintenant
     *  les photos jointes aux tâches. [attachments] = nom de fichier → fichier source local. */
    fun writeExportZip(json: String, attachments: List<Pair<String, File>>, out: OutputStream) {
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry(ZIP_ENTRY_JSON))
            zos.write(json.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            attachments.distinctBy { it.first }.forEach { (name, file) ->
                if (file.exists()) {
                    zos.putNextEntry(ZipEntry(ZIP_ENTRY_ATTACHMENTS_DIR + name))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    }

    /** `true` si [file] est une archive zip (signature « PK »), `false` pour l'ancien format JSON brut. */
    fun isZipFile(file: File): Boolean = file.inputStream().use { input ->
        val b = ByteArray(2)
        input.read(b) == 2 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte()
    }

    /** Lit le JSON d'une sauvegarde : `backup.json` d'une archive zip (nouveau format) ou le
     *  fichier lui-même (ancien format JSON brut, sans pièce jointe — compat ascendante). */
    fun readImportJson(file: File): String {
        if (!isZipFile(file)) {
            if (file.length() > MAX_JSON_BYTES) throw InvalidBackupException("Fichier trop volumineux")
            return file.readText(Charsets.UTF_8)
        }
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(ZIP_ENTRY_JSON)
                ?: throw InvalidBackupException("backup.json manquant dans l'archive")
            zip.getInputStream(entry).use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                copyLimited(input, buffer, MAX_JSON_BYTES)
                return buffer.toString(Charsets.UTF_8.name())
            }
        }
    }

    /** Extrait de [archive] les pièces jointes [wanted] (les noms listés par `backup.json`) vers
     *  [destDir], **en flux** (jamais en mémoire). Anti « Zip Slip » : le nom d'une entrée de
     *  l'archive n'est jamais utilisé comme chemin — on ne cherche que les noms demandés, après
     *  validation ([AttachmentPaths.isSafeName]) ; toute entrée « ../ » est donc ignorée. Taille
     *  réellement copiée plafonnée (par fichier et au total) : l'en-tête d'une archive peut mentir.
     *  Chaque fichier est écrit en `.part` puis déplacé, pour ne jamais laisser un fichier tronqué.
     *  En cas d'erreur, les fichiers créés par cet appel sont supprimés avant de relancer. */
    fun extractAttachments(
        archive: File,
        wanted: Set<String>,
        destDir: File,
        maxFileBytes: Long = MAX_ATTACHMENT_BYTES,
        maxTotalBytes: Long = MAX_TOTAL_ATTACHMENT_BYTES
    ): ExtractResult {
        if (wanted.isEmpty() || !isZipFile(archive)) return ExtractResult(emptySet(), emptyList())
        destDir.mkdirs()
        val extracted = mutableSetOf<String>()
        val created = mutableListOf<File>()
        var total = 0L
        try {
            ZipFile(archive).use { zip ->
                for (name in wanted.filter { AttachmentPaths.isSafeName(it) }) {
                    val entry = zip.getEntry(ZIP_ENTRY_ATTACHMENTS_DIR + name) ?: continue
                    if (entry.isDirectory) continue
                    val target = AttachmentPaths.resolveInside(destDir, name)
                    val part = AttachmentPaths.resolveInside(destDir, "$name.part")
                    val existed = target.exists()
                    try {
                        zip.getInputStream(entry).use { input ->
                            part.outputStream().use { out ->
                                total += copyLimited(input, out, minOf(maxFileBytes, maxTotalBytes - total))
                            }
                        }
                        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    } finally {
                        part.delete()
                    }
                    extracted += name
                    if (!existed) created += target
                }
            }
        } catch (e: Exception) {
            created.forEach { it.delete() }
            throw e
        }
        return ExtractResult(extracted, created)
    }

    /** L'échec vient-il d'un stockage plein ? (copie de l'archive dans le cache, extraction des
     *  photos, écriture en base). Reconnu au message, sur toute la chaîne des causes : Android
     *  écrit « write failed: ENOSPC (No space left on device) », SQLite « database or disk is full
     *  (code 13 SQLITE_FULL) ». Sert à afficher « espace insuffisant » au lieu de « fichier
     *  invalide », qui laissait croire que la sauvegarde était abîmée. */
    fun isOutOfSpace(error: Throwable): Boolean {
        var e: Throwable? = error
        var depth = 0
        while (e != null && depth++ < 10) {
            val msg = e.message.orEmpty()
            if ("ENOSPC" in msg || msg.contains("No space left", ignoreCase = true) ||
                "SQLITE_FULL" in msg || msg.contains("disk is full", ignoreCase = true)) return true
            e = e.cause
        }
        return false
    }

    /** Copie [input] vers [out] en refusant de dépasser [limit] octets (compte les octets
     *  réellement lus). Renvoie le nombre d'octets copiés. */
    fun copyLimited(input: InputStream, out: OutputStream, limit: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            copied += n
            if (copied > limit) throw InvalidBackupException("Fichier trop volumineux")
            out.write(buffer, 0, n)
        }
        return copied
    }
}
