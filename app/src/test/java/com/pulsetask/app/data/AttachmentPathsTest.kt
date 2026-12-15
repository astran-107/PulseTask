// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AttachmentPathsTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test fun `accepte les noms generes par l'appli`() {
        assertTrue(AttachmentPaths.isSafeName("3f2b8c1e-9d4a-4e7b-8a21-5c6d7e8f9a0b.jpg"))
        assertTrue(AttachmentPaths.isSafeName("photo_1.jpg"))
    }

    @Test fun `refuse les noms dangereux ou invalides`() {
        val bad = listOf(
            "", ".", "..", "../evil.jpg", "..\\evil.jpg", "a/b.jpg", "a\\b.jpg", "/etc/passwd",
            ".hidden", "nom avec espace.jpg", "démo.jpg", "x".repeat(200) + ".jpg", "a\u0000b.jpg"
        )
        bad.forEach { assertFalse("devrait être refusé : '$it'", AttachmentPaths.isSafeName(it)) }
        assertFalse(AttachmentPaths.isSafeName(null))
    }

    @Test fun `resolveInside renvoie un fichier du dossier`() {
        val dir = tmp.newFolder("attachments")
        val f = AttachmentPaths.resolveInside(dir, "ok.jpg")
        assertEquals(File(dir.canonicalFile, "ok.jpg"), f.canonicalFile)
    }

    @Test fun `resolveInside refuse de sortir du dossier`() {
        val dir = tmp.newFolder("attachments")
        listOf("../evil", "../../evil", "/etc/passwd", "sub/x.jpg", "..", ".", "").forEach { name ->
            try {
                AttachmentPaths.resolveInside(dir, name)
                fail("devrait lever pour '$name'")
            } catch (expected: IllegalArgumentException) {
                // attendu
            }
        }
    }
}
