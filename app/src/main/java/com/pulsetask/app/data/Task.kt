// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.pulsetask.app.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Entity(tableName = "tasks", indices = [androidx.room.Index("archivedAt")])
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val intervalDays: Int,
    val lastDoneAt: Long,
    val iconKey: String,
    @ColumnInfo(defaultValue = "0")    val snoozedUntil: Long     = 0L,
    @ColumnInfo(defaultValue = "")     val note: String           = "",
    @ColumnInfo(defaultValue = "DAYS") val recurrenceType: String = "DAYS",
    @ColumnInfo(defaultValue = "0")    val weekDays: Int          = 0,
    // Bitmask : bit 0 = dernier jour du mois, bits 1-31 = jours 1-31
    @ColumnInfo(defaultValue = "0")    val monthDays: Int         = 0,
    @ColumnInfo(defaultValue = "0")    val isDisabled: Boolean    = false,
    // ONE_SHOT date fixe (0 = à faire un jour, >0 = date d'échéance)
    @ColumnInfo(defaultValue = "0")    val targetDate: Long       = 0L,
    // -1 and an empty advance are retained for pre-v17 records.
    @ColumnInfo(defaultValue = "-1")   val notifyHour: Int        = -1,
    @ColumnInfo(defaultValue = "")     val notifyAdvance: String  = "",
    // Pièce jointe (photo) : nom de fichier dans filesDir/attachments/, null = aucune.
    @ColumnInfo(defaultValue = "NULL") val attachmentFileName: String? = null,
    @ColumnInfo(defaultValue = "NULL") val recurrenceStartDay: Long? = null,
    @ColumnInfo(defaultValue = "0") val alarmSnoozedUntil: Long = 0L,
    @ColumnInfo(defaultValue = "0") val archivedAt: Long = 0L,
    @ColumnInfo(defaultValue = "") val dateZone: String = "",
    @androidx.room.Embedded val options: TaskOptions = TaskOptions(),
    @ColumnInfo(defaultValue = "0") val inTrash: Boolean = false
)

// targetDate and snoozedUntil represent calendar days, unlike completion and alarm timestamps.
// Keep the original day when travelling west of the zone in which midnight was selected.
private fun Task.localDay(value: Long): Long {
    if (value <= 0L || dateZone.isEmpty()) return value
    val current = java.time.ZoneId.systemDefault()
    if (dateZone == current.id) return value
    val source = runCatching { java.time.ZoneId.of(dateZone) }.getOrNull() ?: return value
    return DateLogic.localDate(value, source).atStartOfDay(current).toInstant().toEpochMilli()
}

val Task.localTargetDate get() = localDay(targetDate)
val Task.localSnoozeDate get() = localDay(snoozedUntil)

// Tâche one-shot marquée comme faite (lastDoneAt > 0 signifie "fait")
val Task.isOneShotDone: Boolean
    get() = recurrenceType == "ONE_SHOT" && lastDoneAt > 0L

val Task.nextDueAt: Long
    get() {
        AnchoredRecurrence.dueDate(this, System.currentTimeMillis())?.let { return it }
        return when (recurrenceType) {
            "ONE_SHOT" -> when {
                lastDoneAt > 0L -> lastDoneAt
                targetDate > 0L -> localTargetDate
                else            -> Long.MAX_VALUE / 2
            }
            "YEARLY" -> DateLogic.localDate(lastDoneAt).plusYears(1)
                .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            "WEEKLY" -> {
                if (weekDays == 0) return DateLogic.addCalendarDays(lastDoneAt, 7)
                val cal = Calendar.getInstance().apply {
                    timeInMillis = lastDoneAt
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
                }
                (0 until 7).forEach {
                    if ((weekDays shr cal.get(Calendar.DAY_OF_WEEK)) and 1 == 1)
                        return cal.timeInMillis
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                DateLogic.addCalendarDays(lastDoneAt, 7)
            }
            "MONTHLY" -> {
                if (monthDays == 0) return DateLogic.addCalendarDays(lastDoneAt, 30)
                val cal = Calendar.getInstance().apply {
                    timeInMillis = lastDoneAt
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
                }
                (0 until 62).forEach {
                    val dom    = cal.get(Calendar.DAY_OF_MONTH)
                    val maxDom = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                    val isLastDay   = (monthDays and 1 == 1) && dom == maxDom
                    val isDayBitSet = dom <= 31 && (monthDays shr dom) and 1 == 1
                    if (isLastDay || isDayBitSet) return cal.timeInMillis
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                DateLogic.addCalendarDays(lastDoneAt, 30)
            }
            // « Tous les N jours » = N jours CALENDAIRES (pas N × 24 h : un jour local dure 23 h ou 25 h
            // au changement d'heure, ce qui faisait tomber l'échéance sur le mauvais jour).
            else -> DateLogic.addCalendarDays(lastDoneAt, intervalDays)
        }
    }

// Reporter = DÉCALER L'ÉCHÉANCE : tant que la tâche n'est pas faite (« Fait » efface snoozedUntil),
// le jour du report EST son échéance — y compris ce jour-là et après (en retard « depuis le report »).
// Avant, le report s'évaporait dès que snoozedUntil était dépassé (à minuit pour un report à une
// date) : le jour même du report, la tâche réapparaissait « en retard » depuis l'ancienne échéance.
// Pour un ONE_SHOT « someday », nextDueAt vaut Long.MAX_VALUE/2 : jamais reporté.
val Task.isSnoozed: Boolean
    get() = if (recurrenceStartDay != null && recurrenceType != "ONE_SHOT")
        snoozedUntil != 0L && localSnoozeDate >= DateLogic.startOfDay(System.currentTimeMillis())
    else localSnoozeDate > nextDueAt

/** Échéance effective : le report éventuel l'emporte (il repousse toujours l'échéance). */
val Task.effectiveDueAt: Long
    get() {
        if (snoozedUntil == 0L) return nextDueAt
        val delayed = localSnoozeDate
        if (recurrenceStartDay != null && recurrenceType != "ONE_SHOT") {
            return if (delayed >= DateLogic.startOfDay(System.currentTimeMillis())) delayed else nextDueAt
        }
        return maxOf(delayed, nextDueAt)
    }

/** Jours calendaires entre [nowMillis] et l'échéance (négatif = en retard ; `Int.MAX_VALUE` = sans date).
 *  Compte des JOURS CALENDAIRES (cf. [DateLogic]) : l'ancienne division par 24 h donnait « un jour de
 *  moins » à toute échéance située après un passage à l'heure d'été. `nowMillis` est un paramètre
 *  pour pouvoir tester n'importe quelle date. */
fun Task.daysRemainingAt(nowMillis: Long): Int {
    val due = if (recurrenceStartDay != null && recurrenceType != "ONE_SHOT") {
        localSnoozeDate.takeIf { it != 0L && it >= DateLogic.startOfDay(nowMillis) }
            ?: AnchoredRecurrence.dueDate(this, nowMillis) ?: effectiveDueAt
    } else effectiveDueAt
    if (due >= Long.MAX_VALUE / 2) return Int.MAX_VALUE
    return DateLogic.calendarDaysBetween(nowMillis, due)
}

val Task.daysRemaining: Int
    get() = daysRemainingAt(System.currentTimeMillis())

// Libellé de récurrence pour le TaskCard (3e ligne)
fun Task.recurrenceLabel(context: Context): String? = when {
    isDisabled || isOneShotDone -> null
    // Ponctuelle datée : dit qu'elle ne reviendra pas (« Un jour » le dit déjà dans son statut)
    recurrenceType == "ONE_SHOT" -> if (targetDate > 0L) context.getString(R.string.rec_one_off) else null
    recurrenceType == "DAYS" ->
        if (intervalDays == 1) context.getString(R.string.rec_every_day)
        else context.resources.getQuantityString(R.plurals.rec_every_n_days, intervalDays, intervalDays)
    recurrenceType == "YEARLY" -> context.getString(R.string.rec_yearly)
    recurrenceType == "WEEKLY" -> {
        val names = context.resources.getStringArray(R.array.day_short_names)
        val days = (1..7).filter { (weekDays shr it) and 1 == 1 }.joinToString(", ") { names[it] }
        if (days.isEmpty()) context.getString(R.string.rec_weekly)
        else context.getString(R.string.rec_weekly_days, days)
    }
    recurrenceType == "MONTHLY" -> {
        val parts = (1..31)
            .filter { (monthDays shr it) and 1 == 1 }
            .map {
                if (it == 1) {
                    context.getString(R.string.month_first_ordinal)
                } else {
                    context.getString(R.string.month_day_format, it)
                }
            }.toMutableList()
        if (monthDays and 1 == 1) {parts.add(context.getString(R.string.month_last_day_short))}
        if (parts.isEmpty()) context.getString(R.string.rec_monthly)
        else context.getString(R.string.rec_monthly_days, parts.joinToString(", "))
    }
    else -> null
}

// Libellé de statut (échéance) — partagé entre TaskCard et la page d'actions
fun Task.statusLabel(context: Context): String {
    val days = daysRemaining
    val dueDateLabel: String = run {
        if (isOneShotDone || (recurrenceType == "ONE_SHOT" && targetDate == 0L)) return@run ""
        val cal = Calendar.getInstance().apply { timeInMillis = effectiveDueAt }
        val today = Calendar.getInstance()
        val locale = Locale.ENGLISH
        val fmt = if (cal.get(Calendar.YEAR) == today.get(Calendar.YEAR))
            SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale,"d MMM"), locale)
        else
            SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale,"d MMM yyyy"), locale)
        fmt.format(cal.time)
    }
    return when {
        isDisabled    -> context.getString(R.string.status_paused)
        isOneShotDone -> {
            val retention = options.archiveAfterDays
            if (retention == AppPreference.RETENTION_NEVER) {
                context.getString(R.string.status_done_kept)
            } else {
                val daysLeft = (retention - ((System.currentTimeMillis() - lastDoneAt) / 86_400_000L).toInt()).coerceAtLeast(0)
                when {
                    options.trashOnCompletion -> when (daysLeft) {
                        0 -> "Done · moves to Trash today"
                        1 -> "Done · moves to Trash tomorrow"
                        else -> "Done · moves to Trash in $daysLeft days"
                    }
                    daysLeft > 1  -> context.resources.getQuantityString(R.plurals.status_done_days, daysLeft, daysLeft)
                    daysLeft == 1 -> context.getString(R.string.status_done_tomorrow)
                    else          -> context.getString(R.string.status_done_today)
                }
            }
        }
        recurrenceType == "ONE_SHOT" && targetDate == 0L -> context.getString(R.string.status_someday)
        // « Reporté » seulement tant que le jour du report est à venir ; ce jour-là et après, statut
        // normal sur la date du report (avant : « Reporté — demain » s'affichait le jour même).
        isSnoozed && days == 1 -> context.getString(R.string.status_snoozed_tomorrow, dueDateLabel)
        isSnoozed && days > 1  -> context.resources.getQuantityString(R.plurals.status_snoozed_days, days, days, dueDateLabel)
        days < -1  -> context.resources.getQuantityString(R.plurals.status_overdue_days, -days, -days, dueDateLabel)
        days == -1 -> context.getString(R.string.status_overdue_1day, dueDateLabel)
        days == 0  -> context.getString(R.string.status_today, dueDateLabel)
        days == 1  -> context.getString(R.string.status_tomorrow, dueDateLabel)
        else       -> context.resources.getQuantityString(R.plurals.status_in_days, days, days, dueDateLabel)
    }
}
