// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.backup

import com.pulsetask.app.data.ChecklistItem
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskHistory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupManagerTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun zipOf(vararg entries: Pair<String, ByteArray>): File {
        val f = tmp.newFile()
        ZipOutputStream(f.outputStream()).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name)); zos.write(data); zos.closeEntry()
            }
        }
        return f
    }

    private fun task(title: String, attachment: String? = null, id: Int = 1) = Task(
        id = id, title = title, intervalDays = 7, lastDoneAt = 1_700_000_000_000L, iconKey = "home",
        recurrenceType = "WEEKLY", weekDays = 1 shl 3, note = "une note", notifyHour = 9,
        notifyAdvance = "J2", attachmentFileName = attachment
    )

    private fun minimalJson(version: Int, attachment: String? = null): String {
        val att = if (attachment != null) ""","attachmentFileName":"$attachment"""" else ""
        return """{"version":$version,"tasks":[{"id":1,"title":"T","intervalDays":1,"lastDoneAt":0,"iconKey":"home"$att}]}"""
    }

    // ── Lecture du JSON ─────────────────────────────────────────────────────

    @Test fun `readImportJson lit backup json dans une archive`() {
        val z = zipOf("backup.json" to "{\"a\":1}".toByteArray())
        assertEquals("{\"a\":1}", BackupManager.readImportJson(z))
    }

    @Test fun `readImportJson refuse une archive sans backup json`() {
        val z = zipOf("autre.txt" to "x".toByteArray())
        try {
            BackupManager.readImportJson(z)
            fail("devrait lever")
        } catch (expected: InvalidBackupException) {
        }
    }

    @Test fun `readImportJson accepte l'ancien format JSON brut`() {
        val f = tmp.newFile().apply { writeText(minimalJson(10)) }
        assertEquals(minimalJson(10), BackupManager.readImportJson(f))
    }

    // ── Zip Slip ────────────────────────────────────────────────────────────

    @Test fun `extractAttachments ignore les entrees qui sortent du dossier`() {
        val root = tmp.newFolder("root")
        val dest = File(root, "attachments")
        val z = zipOf(
            "backup.json" to "{}".toByteArray(),
            "attachments/ok.jpg" to "photo".toByteArray(),
            "attachments/../../evil.txt" to "pwned".toByteArray(),
            "attachments/..\\evil2.txt" to "pwned".toByteArray(),
            "../evil3.txt" to "pwned".toByteArray()
        )
        // noms demandés = ce que backup.json pourrait (malicieusement) lister
        val wanted = setOf("ok.jpg", "../../evil.txt", "..\\evil2.txt", "../evil3.txt")

        val result = BackupManager.extractAttachments(z, wanted, dest)

        assertEquals(setOf("ok.jpg"), result.extracted)
        assertArrayEquals("photo".toByteArray(), File(dest, "ok.jpg").readBytes())
        // Aucun fichier hostile nulle part sous le dossier de test
        val all = tmp.root.walkTopDown().filter { it.isFile }.map { it.name }.toList()
        assertFalse("un fichier hostile a été écrit : $all", all.any { it.startsWith("evil") })
    }

    @Test fun `extractAttachments n'extrait que les noms demandes`() {
        val dest = tmp.newFolder("att")
        val z = zipOf("attachments/a.jpg" to "A".toByteArray(), "attachments/b.jpg" to "B".toByteArray())
        val result = BackupManager.extractAttachments(z, setOf("a.jpg"), dest)
        assertEquals(setOf("a.jpg"), result.extracted)
        assertFalse(File(dest, "b.jpg").exists())
    }

    // ── Limites de taille ───────────────────────────────────────────────────

    @Test fun `extractAttachments refuse un fichier trop gros et nettoie`() {
        val dest = tmp.newFolder("att")
        val z = zipOf("attachments/a.jpg" to ByteArray(100), "attachments/big.jpg" to ByteArray(1000))
        try {
            BackupManager.extractAttachments(z, setOf("a.jpg", "big.jpg"), dest, maxFileBytes = 500)
            fail("devrait lever")
        } catch (expected: InvalidBackupException) {
        }
        assertFalse("le fichier créé avant l'échec doit être retiré", File(dest, "a.jpg").exists())
        assertFalse(File(dest, "big.jpg").exists())
        assertFalse("pas de reliquat .part", File(dest, "big.jpg.part").exists())
    }

    @Test fun `extractAttachments plafonne aussi le total`() {
        val dest = tmp.newFolder("att")
        val z = zipOf("attachments/a.jpg" to ByteArray(400), "attachments/b.jpg" to ByteArray(400))
        try {
            BackupManager.extractAttachments(z, setOf("a.jpg", "b.jpg"), dest, maxFileBytes = 500, maxTotalBytes = 600)
            fail("devrait lever")
        } catch (expected: InvalidBackupException) {
        }
    }

    @Test fun `un retour arriere ne supprime pas un fichier deja present`() {
        val dest = tmp.newFolder("att")
        File(dest, "deja.jpg").writeText("ancien")
        val z = zipOf("attachments/deja.jpg" to "nouveau".toByteArray(), "attachments/big.jpg" to ByteArray(1000))
        try {
            BackupManager.extractAttachments(z, setOf("deja.jpg", "big.jpg"), dest, maxFileBytes = 500)
            fail("devrait lever")
        } catch (expected: InvalidBackupException) {
        }
        assertTrue("un fichier qui existait avant ne doit jamais être supprimé", File(dest, "deja.jpg").exists())
    }

    // ── importFromJson ──────────────────────────────────────────────────────

    @Test fun `importFromJson ignore un nom de piece jointe dangereux`() {
        val bad = BackupManager.importFromJson(minimalJson(12, "../../databases/maintask_db"))
        assertNull(bad.tasks[0].attachmentFileName)
        val ok = BackupManager.importFromJson(minimalJson(12, "abc123.jpg"))
        assertEquals("abc123.jpg", ok.tasks[0].attachmentFileName)
    }

    @Test fun `importFromJson refuse une version plus recente`() {
        try {
            BackupManager.importFromJson(minimalJson(99))
            fail("devrait lever")
        } catch (e: UnsupportedBackupVersionException) {
            assertEquals(99, e.version)
        }
    }

    @Test fun `importFromJson accepte un export ancien sans checklist ni historique`() {
        val data = BackupManager.importFromJson(minimalJson(8))
        assertEquals(1, data.tasks.size)
        assertTrue(data.checklist.isEmpty())
        assertTrue(data.history.isEmpty())
        assertNull(data.settings)
    }

    // ── Aller-retour ────────────────────────────────────────────────────────

    @Test fun `export puis import conservent toutes les donnees`() {
        val tasks = listOf(task("Courses", attachment = "p1.jpg", id = 3))
        val history = listOf(TaskHistory(taskId = 3, doneAt = 1_700_000_100_000L))
        val checklist = listOf(
            ChecklistItem(taskId = 3, label = "Lait", isChecked = true, position = 0),
            ChecklistItem(taskId = 3, label = "Œufs", isChecked = false, position = 1)
        )
        val settings = BackupSettings("COBALT_PRO", 11, "J3", 30, completedCount = 12, completedSince = 1_690_000_000_000L)

        val json = BackupManager.exportToJson(tasks, history, settings, checklist)
        val back = BackupManager.importFromJson(json)

        assertEquals(tasks[0].copy(), back.tasks[0])
        assertEquals(history[0].doneAt, back.history[0].doneAt)
        assertEquals(listOf("Lait" to true, "Œufs" to false), back.checklist.map { it.label to it.isChecked })
        assertEquals(settings, back.settings)
    }

    @Test fun `export zip puis lecture et extraction redonnent les memes octets`() {
        val src = tmp.newFolder("src")
        val photo = ByteArray(5000) { (it % 251).toByte() }
        File(src, "p1.jpg").writeBytes(photo)
        val json = BackupManager.exportToJson(listOf(task("T", "p1.jpg")), emptyList())
        val zip = tmp.newFile()
        zip.outputStream().use { BackupManager.writeExportZip(json, listOf("p1.jpg" to File(src, "p1.jpg")), it) }

        assertEquals(json, BackupManager.readImportJson(zip))
        val dest = tmp.newFolder("dest")
        val r = BackupManager.extractAttachments(zip, setOf("p1.jpg"), dest)
        assertEquals(setOf("p1.jpg"), r.extracted)
        assertArrayEquals(photo, File(dest, "p1.jpg").readBytes())
    }

    // ── Stockage plein : message « espace insuffisant » au lieu de « fichier invalide » ──

    @Test fun `stockage plein reconnu - Android, Java, SQLite, et dans une cause`() {
        assertTrue(BackupManager.isOutOfSpace(java.io.IOException("write failed: ENOSPC (No space left on device)")))
        assertTrue(BackupManager.isOutOfSpace(java.io.IOException("No space left on device")))
        assertTrue(BackupManager.isOutOfSpace(RuntimeException("database or disk is full (code 13 SQLITE_FULL)")))
        assertTrue(BackupManager.isOutOfSpace(RuntimeException("échec", java.io.IOException("write failed: ENOSPC"))))
    }

    @Test fun `autres erreurs - pas un stockage plein`() {
        assertFalse(BackupManager.isOutOfSpace(InvalidBackupException("Fichier illisible")))
        assertFalse(BackupManager.isOutOfSpace(UnsupportedBackupVersionException(99)))
        assertFalse(BackupManager.isOutOfSpace(java.io.IOException(null as String?)))
    }
}
