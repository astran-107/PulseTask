// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.isSnoozed
import com.pulsetask.app.data.localSnoozeDate
import com.pulsetask.app.data.localTargetDate
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Calendar

/**
 * Jours du mois (1..31) où [task] tombe, selon sa règle de récurrence — pour la vue calendrier.
 * Pure règle de calendrier : n'exclut PAS les tâches en pause ou déjà terminées, à filtrer par l'appelant.
 *
 * - WEEKLY/MONTHLY : règle de calendrier fixe (indépendante de lastDoneAt), donc fiable pour
 *   n'importe quel mois passé ou futur.
 * - DAYS (intervalle) : ancrée sur lastDoneAt, donc fiable pour la toute prochaine occurrence
 *   seulement ; les suivantes supposent une réalisation « à l'heure » à chaque fois.
 * - ONE_SHOT : une seule occurrence (sa date cible), aucune pour une tâche « à faire un jour ».
 * - Tâche REPORTÉE ([isSnoozed]) : son échéance est décalée au jour du report — rien n'est prévu
 *   avant ce jour, il s'affiche lui-même, et la règle reprend après lui (avant, le calendrier
 *   ignorait le report : la tâche restait affichée à son ancienne date).
 */
fun Task.occurrencesInMonth(year: Int, month: Int): List<Int> {
    val monthStartCal = Calendar.getInstance().apply {
        clear(); set(year, month, 1)
    }
    val daysInMonth = monthStartCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDay    = LocalDate.of(year, month + 1, 1)
    val reportDay: LocalDate? = if (isSnoozed) DateLogic.localDate(localSnoozeDate) else null
    // Jours de la règle (WEEKLY/MONTHLY) corrigés par un report éventuel.
    fun withReport(ruleDays: List<Int>): List<Int> {
        if (reportDay == null) return ruleDays
        val after = ruleDays.filter { firstDay.withDayOfMonth(it).isAfter(reportDay) }
        val inMonth = reportDay.year == year && reportDay.monthValue == month + 1
        return if (inMonth) (after + reportDay.dayOfMonth).distinct().sorted() else after
    }

    return when (recurrenceType) {
        "ONE_SHOT" -> {
            if (targetDate <= 0L) emptyList()
            else {
                val day = reportDay ?: DateLogic.localDate(localTargetDate)
                if (day.year == year && day.monthValue == month + 1) listOf(day.dayOfMonth)
                else emptyList()
            }
        }
        "WEEKLY" -> {
            if (weekDays == 0) emptyList()
            else withReport((1..daysInMonth).filter { day ->
                val cal = Calendar.getInstance().apply { clear(); set(year, month, day) }
                (weekDays shr cal.get(Calendar.DAY_OF_WEEK)) and 1 == 1
            })
        }
        "MONTHLY" -> {
            if (monthDays == 0) emptyList()
            else withReport((1..daysInMonth).filter { day ->
                val isLastDay    = (monthDays and 1 == 1) && day == daysInMonth
                val isDayBitSet  = (monthDays shr day) and 1 == 1
                isLastDay || isDayBitSet
            })
        }
        else -> { // "DAYS"
            if (intervalDays <= 0) return emptyList()
            // Jours CALENDAIRES depuis le jour de la dernière réalisation (même règle que
            // Task.nextDueAt) : des pas de N × 24 h dérivaient d'un jour après un changement d'heure.
            // Reportée : on repart du jour du report, qui compte lui-même (k = 0).
            val anchor     = reportDay ?: DateLogic.localDate(lastDoneAt)
            val firstK     = if (reportDay != null) 0L else 1L
            val lastDay    = firstDay.withDayOfMonth(daysInMonth)
            val daysToFirst = ChronoUnit.DAYS.between(anchor, firstDay)
            // plus petit k ≥ firstK tel que anchor + k × intervalDays ≥ premier jour du mois
            var k = maxOf(firstK, Math.floorDiv(daysToFirst + intervalDays - 1, intervalDays.toLong()))
            val result = mutableListOf<Int>()
            while (true) {
                val day = anchor.plusDays(k * intervalDays)
                if (day.isAfter(lastDay)) break
                result.add(day.dayOfMonth)
                k++
            }
            result
        }
    }
}
