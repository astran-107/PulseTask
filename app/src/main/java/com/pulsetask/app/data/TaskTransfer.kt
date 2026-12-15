// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Transfert complet d'une tâche d'un PulseTask à un autre, par QR code : tout sauf la photo (trop
 * grosse : elle est dessinée SOUS le QR code, sur la même image, cf. [QrCardLayout]), l'historique, un report en cours, la pause et le compteur. Contenu compact (QR lisible
 * sur tous les téléphones) : « MAINTASK: » suivi d'un JSON à clés courtes.
 *
 * **Version** : [FORMAT] ne change que si le CONTENU transféré change (un champ ajouté ou
 * modifié), jamais pour un changement d'apparence. Règle de l'utilisateur, sans import partiel :
 * même format → transfert ; QR d'un format plus récent → refus (« mettez à jour ») ; QR d'un
 * format plus ancien → transfert, en signalant que l'expéditeur peut se mettre à jour. La version
 * de l'appli de l'expéditeur voyage aussi, pour des messages clairs. Règles pures, testées en JUnit.
 */
object TaskTransfer {
    const val PREFIX = "MAINTASK:"
    const val FORMAT = 4

    // Bornes défensives : un QR code peut venir de n'importe où.
    private const val MAX_TITLE = 200
    private const val MAX_NOTE = 5000
    private const val MAX_ITEMS = 200
    private const val MAX_LABEL = 200
    private val RECURRENCES = setOf("ONE_SHOT", "DAYS", "WEEKLY", "MONTHLY", "YEARLY")
    private val ADVANCE = Regex("^J\\d{1,2}$")

    sealed interface Result {
        /** Tâche lue ([TaskDraft.senderOutdated] si le QR vient d'un format plus ancien). */
        data class Ok(val draft: TaskDraft) : Result
        /** QR d'une version plus récente de PulseTask ([appVersion] de l'expéditeur). */
        data class TooNew(val appVersion: String) : Result
        /** Pas un QR code de tâche PulseTask. */
        data object Invalid : Result
    }

    /** Contenu du QR code de [task]. La prochaine échéance voyage en JOUR (« 2026-11-09 »), pas en
     *  instant : aucun décalage possible d'un fuseau horaire à l'autre. */
    fun encode(
        task: Task,
        items: List<DraftItem>,
        appVersion: String,
        /** Rapport largeur / hauteur de la photo dessinée sous le QR code (cf. [QrCardLayout]), null sans photo. */
        photoAspect: Float?,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val json = JSONObject()
        json.put("f", FORMAT)
        json.put("o", task.options.json(portable = true))
        json.put("a", appVersion)
        json.put("t", task.title)
        if (task.note.isNotBlank()) json.put("n", task.note)
        if (items.isNotEmpty()) {
            json.put("i", JSONArray().apply {
                items.forEach { put(JSONArray().put(it.label).put(if (it.checked) 1 else 0)) }
            })
        }
        json.put("c", task.iconKey)
        json.put("r", task.recurrenceType)
        task.recurrenceStartDay?.let { json.put("sd", it) }
        when (task.recurrenceType) {
            "DAYS"    -> json.put("d", task.intervalDays)
            "WEEKLY"  -> json.put("w", task.weekDays)
            "MONTHLY" -> json.put("m", task.monthDays)
        }
        // Échéance selon la règle, sans un report en cours (qui ne voyage pas).
        val due = if (task.recurrenceType == "ONE_SHOT") task.localTargetDate else task.nextDueAt
        if (due > 0L) json.put("due", DateLogic.localDate(due, zone).toString())
        if (task.notifyHour != -1) json.put("h", task.notifyHour)
        if (task.notifyAdvance.isNotEmpty()) json.put("v", task.notifyAdvance)
        if (photoAspect != null && photoAspect > 0f) {
            json.put("p", 1)
            json.put("pa", (photoAspect * 1000).roundToInt())
        }
        return PREFIX + json.toString()
    }

    fun isTransfer(text: String?): Boolean = text?.trimStart()?.startsWith(PREFIX) == true

    /** [currentFormat] : celui de cette appli (paramètre pour tester les versions à venir). */
    fun decode(text: String?, zone: ZoneId = ZoneId.systemDefault(), currentFormat: Int = FORMAT): Result {
        if (!isTransfer(text)) return Result.Invalid
        val json = try {
            JSONObject(text!!.trimStart().removePrefix(PREFIX))
        } catch (e: Exception) {
            return Result.Invalid
        }
        val format = json.optInt("f", 0)
        if (format <= 0) return Result.Invalid
        if (format > currentFormat) return Result.TooNew(json.optString("a", "?"))

        val recurrence = json.optString("r", "")
        if (recurrence !in RECURRENCES || (format < 2 && recurrence == "YEARLY")) return Result.Invalid
        val interval = json.optInt("d", 0)
        if (recurrence == "DAYS" && interval <= 0) return Result.Invalid

        val items = mutableListOf<DraftItem>()
        json.optJSONArray("i")?.let { array ->
            for (k in 0 until minOf(array.length(), MAX_ITEMS)) {
                val pair = array.optJSONArray(k) ?: continue
                val label = pair.optString(0, "").trim().take(MAX_LABEL)
                if (label.isNotEmpty()) items += DraftItem(label, pair.optInt(1, 0) == 1)
            }
        }
        val dueAt = json.optString("due", "").takeIf { it.isNotEmpty() }?.let { day ->
            try {
                LocalDate.parse(day).atStartOfDay(zone).toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        } ?: 0L
        return Result.Ok(TaskDraft(
            title          = json.optString("t", "").trim().take(MAX_TITLE),
            note           = json.optString("n", "").take(MAX_NOTE),
            items          = items,
            iconKey        = json.optString("c", "").takeIf { it.isNotEmpty() },
            recurrenceType = recurrence,
            recurrenceStartDay = if (recurrence == "ONE_SHOT") null else AnchoredRecurrence.readStartDay(json.optLong("sd", Long.MIN_VALUE)),
            intervalDays   = if (recurrence == "DAYS") interval else 0,
            weekDays       = if (recurrence == "WEEKLY") json.optInt("w", 0) and 0xFE else 0,
            monthDays      = if (recurrence == "MONTHLY") json.optInt("m", 0) else 0,
            dueAt          = dueAt,
            notifyHour     = json.optInt("h", -1).takeIf { it in 0..23 } ?: -1,
            options = TaskOptions.read(json.optJSONObject("o"), portable = true),
            notifyAdvance = json.optString("v", "").let { value ->
                when {
                    value.isEmpty() || ADVANCE.matches(value) -> value
                    format >= 3 -> EarlyOffset.encode(EarlyOffset.parse(value))
                    else -> ""
                }
            },
            photoExpected  = json.optInt("p", 0) == 1,
            photoAspect    = json.optInt("pa", 0).takeIf { it in 100..10_000 }?.let { it / 1000f } ?: 0f,
            senderOutdated = format < currentFormat
        ))
    }

    /**
     * `lastDoneAt` d'une tâche récurrente reçue pour que sa prochaine échéance soit [firstDue], celle
     * de l'expéditeur (sinon « tous les 180 jours » repartait de la date de réception). Jours fixes :
     * la veille (l'échéance suivante est le premier jour de la règle APRÈS `lastDoneAt`) ; sans jour
     * choisi, la règle est un intervalle fixe (7 ou 30 jours, cf. [nextDueAt]).
     */
    fun lastDoneForFirstDue(recurrenceType: String, intervalDays: Int, weekDays: Int, monthDays: Int, firstDue: Long): Long =
        when {
            recurrenceType == "YEARLY" -> DateLogic.localDate(firstDue).minusYears(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            recurrenceType == "DAYS"                    -> DateLogic.addCalendarDays(firstDue, -intervalDays)
            recurrenceType == "WEEKLY" && weekDays == 0   -> DateLogic.addCalendarDays(firstDue, -7)
            recurrenceType == "MONTHLY" && monthDays == 0 -> DateLogic.addCalendarDays(firstDue, -30)
            else                                        -> DateLogic.addCalendarDays(firstDue, -1)
        }
}
