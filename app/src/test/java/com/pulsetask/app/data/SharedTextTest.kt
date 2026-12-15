// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Partage d'une tâche en texte (écriture et relecture). */
class SharedTextTest {

    @Test fun `premiere ligne = titre, signes de liste = elements, le reste = note`() {
        val draft = SharedText.parse("Courses\nCarte fidélité : 1234\n- Lait\n✓ Pain\nPasser avant 18 h")
        assertEquals("Courses", draft.title)
        assertEquals("Carte fidélité : 1234\nPasser avant 18 h", draft.note)
        assertEquals(listOf(DraftItem("Lait", false), DraftItem("Pain", true)), draft.items)
    }

    @Test fun `un tiret ne fait un element qu'en debut de ligne suivi d'une espace`() {
        assertEquals(DraftItem("55-22=33", false), SharedText.parseItem("- 55-22=33"))
        assertNull(SharedText.parseItem("-5 °C"))
        assertEquals(DraftItem("-5 °C", false), SharedText.parseItem("- -5 °C"))
        assertNull(SharedText.parseItem("Prix : 12 - 3 €"))
        assertNull(SharedText.parseItem("- "))
        val draft = SharedText.parse("Calcul\n-5 °C ce matin\n- 55-22=33")
        assertEquals("-5 °C ce matin", draft.note)
        assertEquals(listOf(DraftItem("55-22=33", false)), draft.items)
    }

    @Test fun `signes des autres applis de notes`() {
        assertEquals(DraftItem("Lait", false), SharedText.parseItem("  • Lait"))
        assertEquals(DraftItem("Lait", false), SharedText.parseItem("– Lait"))
        assertEquals(DraftItem("Lait", false), SharedText.parseItem("☐ Lait"))
        assertEquals(DraftItem("Lait", false), SharedText.parseItem("- [ ] Lait"))
        assertEquals(DraftItem("Pain", true), SharedText.parseItem("☑ Pain"))
        assertEquals(DraftItem("Pain", true), SharedText.parseItem("- [x] Pain"))
        assertEquals(DraftItem("Pain", true), SharedText.parseItem("✔ Pain"))
    }

    @Test fun `les lignes d'info (recurrence, date) sont ignorees`() {
        val draft = SharedText.parse("Courses\n- Lait\n🔁 Toutes les semaines : lun. · prochaine : lun. 9 nov.\n📅 lun. 9 nov.")
        assertEquals("", draft.note)
        assertEquals(1, draft.items.size)
    }

    @Test fun `l'objet devient le titre, sans doublon avec la premiere ligne`() {
        val mail = SharedText.parse("Bonjour,\nN'oublie pas le pain.", subject = "Courses de samedi")
        assertEquals("Courses de samedi", mail.title)
        assertEquals("Bonjour,\nN'oublie pas le pain.", mail.note)
        val ours = SharedText.parse("Courses\n- Lait", subject = "Courses")
        assertEquals("Courses", ours.title)
        assertEquals("", ours.note)
        assertEquals(listOf(DraftItem("Lait", false)), ours.items)
    }

    @Test fun `titre trop long coupe, texte complet garde dans la note`() {
        val long = "Penser à appeler le plombier pour la fuite sous l'évier de la cuisine avant les vacances de Noël sinon gare"
        val draft = SharedText.parse(long + "\nDétails")
        assertTrue(draft.title.length <= SharedText.MAX_TITLE + 1)
        assertTrue(draft.title.endsWith("…"))
        assertEquals("$long\nDétails", draft.note)
    }

    @Test fun `liste sans titre, fins de ligne Windows, lignes vides en bord de note`() {
        val draft = SharedText.parse("\r\n- Lait\r\n- Pain\r\n")
        assertEquals("", draft.title)
        assertEquals(2, draft.items.size)
        val spaced = SharedText.parse("Titre\n\n\nUne note\n\nSuite\n\n")
        assertEquals("Une note\n\nSuite", spaced.note)
    }

    @Test fun `ecriture du format`() {
        val text = SharedText.format(
            "Courses", "Carte : 1234", listOf(DraftItem("Lait", false), DraftItem("Pain", true)),
            "🔁 Toutes les semaines"
        )
        assertEquals("Courses\nCarte : 1234\n- Lait\n✓ Pain\n🔁 Toutes les semaines", text)
        assertEquals("Seul", SharedText.format("Seul", " ", emptyList()))
    }

    @Test fun `aller-retour, une tache envoyee puis relue redonne la meme chose`() {
        val items = listOf(DraftItem("Lait", false), DraftItem("55-22=33", true), DraftItem("-5 °C", false))
        val text = SharedText.format("Courses", "Carte : 1234\nRayon frais", items, "📅 lun. 9 nov.")
        listOf(null, "Courses").forEach { subject ->
            val back = SharedText.parse(text, subject)
            assertEquals("Courses", back.title)
            assertEquals("Carte : 1234\nRayon frais", back.note)
            assertEquals(items, back.items)
        }
    }

    @Test fun `collage dans PulseTask, signe de liste retire`() {
        assertEquals("Lait", SharedText.stripItemMarker("- Lait"))
        assertEquals("Pain", SharedText.stripItemMarker("✓ Pain"))
        assertEquals("-5 °C", SharedText.stripItemMarker(" -5 °C "))
    }

    @Test fun `tache vide`() {
        assertTrue(SharedText.parse("  \n ").isEmpty)
        assertTrue(!TaskDraft("", "", emptyList(), "photo.jpg").isEmpty)
    }
}
