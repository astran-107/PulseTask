// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

/** Élément de liste d'une tâche reçue (pas encore en base). */
data class DraftItem(val label: String, val checked: Boolean)

/**
 * Tâche reçue d'un partage, à vérifier dans le formulaire avant d'être enregistrée. Un partage
 * en texte ne donne que titre, note, liste (et photo) ; un QR code (cf. [TaskTransfer]) donne tout.
 */
data class TaskDraft(
    val title: String,
    val note: String,
    val items: List<DraftItem>,
    val attachmentFileName: String? = null,
    // ── Transfert complet (QR code) : null / valeurs neutres pour un partage en texte ──
    val iconKey: String? = null,
    val recurrenceType: String? = null,
    val intervalDays: Int = 0,
    val weekDays: Int = 0,
    val monthDays: Int = 0,
    /** Prochaine échéance (minuit local), 0 = sans date (« Un jour »). */
    val dueAt: Long = 0L,
    val options: TaskOptions = TaskOptions(),
    val notifyHour: Int = -1,
    val notifyAdvance: String = "",
    /** La tâche d'origine a une photo, dessinée sous le QR code ([photoAspect] = sa forme). Reste
     *  vrai si elle n'a pas pu être découpée dans l'image reçue (le formulaire invite à la reprendre). */
    val photoExpected: Boolean = false,
    val photoAspect: Float = 0f,
    /** QR code d'une version plus ancienne de PulseTask (transfert fait, l'expéditeur peut se mettre à jour). */
    val senderOutdated: Boolean = false,
    val recurrenceStartDay: Long? = null
) {
    val isEmpty: Boolean
        get() = title.isBlank() && note.isBlank() && items.isEmpty() && attachmentFileName == null
}

/**
 * Partage d'une tâche en texte, lisible par tous (SMS, mail, messagerie) et relu par PulseTask
 * (« Partager vers PulseTask »). Un seul format dans les deux sens :
 *
 * ```
 * Courses                       ← titre
 * Carte fidélité : 1234 5678    ← note
 * - Lait                        ← élément
 * ✓ Pain                        ← élément coché
 * 🔁 Toutes les semaines : lun.  ← ligne d'info (récurrence, date), ignorée à la relecture
 * ```
 *
 * Un élément = un signe de liste EN DÉBUT de ligne SUIVI D'UNE ESPACE : « - 55-22=33 » donne
 * l'élément « 55-22=33 », « -5 °C » reste dans la note. Les signes des autres applis de notes
 * (•, ☐, ☑, [ ], [x]…) sont reconnus aussi. Règles pures, testées en JUnit.
 */
object SharedText {
    /** Au-delà, le titre est coupé (le texte complet reste dans la note). */
    const val MAX_TITLE = 100
    const val RECURRENCE_MARK = "🔁"
    const val DATE_MARK = "📅"

    private const val UNCHECKED_MARK = "-"
    private const val CHECKED_MARK = "✓"

    // Du plus long au plus court : « - [x] » doit être reconnu avant « - ».
    private val CHECKED = listOf("- [x]", "- [X]", "* [x]", "* [X]", "[x]", "[X]", "✓", "✔", "☑", "☒", "✅")
    private val UNCHECKED = listOf("- [ ]", "* [ ]", "[ ]", "-", "–", "—", "•", "*", "☐", "□", "▢", "◻")
    private val MARKERS: List<Pair<String, Boolean>> =
        (CHECKED.map { it to true } + UNCHECKED.map { it to false }).sortedByDescending { it.first.length }

    /** L'élément décrit par [line], ou `null` si la ligne n'en est pas un. */
    fun parseItem(line: String): DraftItem? {
        val text = line.trimStart()
        for ((marker, checked) in MARKERS) {
            if (text.length > marker.length && text.startsWith(marker) && text[marker.length].isWhitespace()) {
                val label = text.substring(marker.length).trim()
                return if (label.isNotEmpty()) DraftItem(label, checked) else null
            }
        }
        return null
    }

    /** [line] sans son signe de liste éventuel (collage d'une liste dans PulseTask). */
    fun stripItemMarker(line: String): String = parseItem(line)?.label ?: line.trim()

    private fun isInfoLine(line: String): Boolean {
        val text = line.trimStart()
        return text.startsWith(RECURRENCE_MARK) || text.startsWith(DATE_MARK)
    }

    /** Titre trop long coupé à un mot entier, avec « … ». */
    private fun cutTitle(title: String): String {
        if (title.length <= MAX_TITLE) return title
        val cut = title.take(MAX_TITLE)
        val space = cut.lastIndexOf(' ')
        return (if (space >= MAX_TITLE / 2) cut.take(space) else cut).trimEnd() + "…"
    }

    /**
     * Lit un texte reçu. [subject] (objet d'un mail, titre d'une page web) devient le titre ;
     * sinon c'est la 1ʳᵉ ligne. Éléments de liste dans l'ordre, le reste dans la note.
     */
    fun parse(text: String, subject: String? = null): TaskDraft {
        var lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val firstIndex = lines.indexOfFirst { it.isNotBlank() }
        val subj = subject?.trim().orEmpty()
        var title = ""
        if (subj.isNotEmpty()) {
            title = subj
            // Nos propres partages mettent le titre en objet ET en 1ʳᵉ ligne : pas de doublon.
            if (firstIndex >= 0 && lines[firstIndex].trim() == subj) lines = lines.drop(firstIndex + 1)
        } else if (firstIndex >= 0 && parseItem(lines[firstIndex]) == null && !isInfoLine(lines[firstIndex])) {
            title = lines[firstIndex].trim()
            lines = lines.drop(firstIndex + 1)
        }
        val noteLines = mutableListOf<String>()
        if (title.length > MAX_TITLE) {
            noteLines += title
            title = cutTitle(title)
        }
        val items = mutableListOf<DraftItem>()
        for (line in lines) {
            if (isInfoLine(line)) continue
            val item = parseItem(line)
            if (item != null) items += item else noteLines += line.trimEnd()
        }
        val note = noteLines.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }.joinToString("\n")
        return TaskDraft(title, note, items)
    }

    /** Écrit une tâche dans le format partagé. [infoLine] commence par [RECURRENCE_MARK] ou [DATE_MARK]. */
    fun format(title: String, note: String, items: List<DraftItem>, infoLine: String? = null): String =
        buildList {
            add(title.trim())
            if (note.isNotBlank()) add(note.trim())
            items.forEach { add((if (it.checked) CHECKED_MARK else UNCHECKED_MARK) + " " + it.label) }
            if (infoLine != null) add(infoLine)
        }.joinToString("\n")
}
