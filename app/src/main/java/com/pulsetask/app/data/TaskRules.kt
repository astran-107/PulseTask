// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

/**
 * Règles métier PURES (aucune dépendance Android, l'heure est passée en paramètre) : testables en
 * JUnit. La logique qui touche la base, les notifications et les préférences est dans [TaskActions].
 */
object TaskRules {

    /** Le report a-t-il un sens ? Pas pour une tâche en pause, déjà terminée, ni pour une tâche
     *  « un jour » (ponctuelle sans date : elle n'a pas d'échéance à repousser). */
    fun canSnooze(task: Task): Boolean =
        !task.isDisabled && !task.isOneShotDone &&
            !(task.recurrenceType == "ONE_SHOT" && task.targetDate == 0L)

    /**
     * « Reporter N jours » = **décaler l'échéance de N jours calendaires**, à partir du plus tardif
     * entre maintenant et l'échéance effective : en retard ou du jour → N jours à partir
     * d'aujourd'hui ; à venir → échéance + N jours ; déjà reportée → on repousse encore. Toujours
     * strictement après l'échéance, donc toujours efficace. `null` si le report n'a pas de sens.
     * (Avant : `maintenant + N jours`, sans effet visible sur une tâche due plus tard que ça.)
     * Résultat au **minuit local** du jour visé, comme une date d'échéance ([Task.targetDate]) et
     * comme « Reporter jusqu'au… » : un report est un JOUR, pas une heure.
     */
    fun snoozeTarget(task: Task, days: Int, nowMillis: Long): Long? {
        if (days <= 0 || !canSnooze(task)) return null
        val base = maxOf(nowMillis, task.effectiveDueAt)
        return DateLogic.startOfDay(DateLogic.addCalendarDays(base, days))
    }

    /** Premier jour (minuit local) qu'on peut choisir pour « reporter jusqu'au… » : demain au plus tôt
     *  (« aujourd'hui » est déjà passé à minuit), et toujours APRÈS l'échéance effective. */
    fun minSnoozeDate(task: Task, nowMillis: Long): Long {
        val tomorrow = DateLogic.startOfDay(DateLogic.addCalendarDays(nowMillis, 1))
        if (!canSnooze(task)) return tomorrow
        val dayAfterDue = DateLogic.startOfDay(DateLogic.addCalendarDays(task.effectiveDueAt, 1))
        return maxOf(tomorrow, dayAfterDue)
    }

    fun isValidSnoozeDate(task: Task, dateMillis: Long, nowMillis: Long): Boolean =
        canSnooze(task) && DateLogic.startOfDay(dateMillis) >= minSnoozeDate(task, nowMillis)

    // ── « Aujourd'hui » (filtre de la liste, tuile, titre du widget) ─────────

    /** La tâche est-elle « à faire aujourd'hui » : en retard ou due aujourd'hui, et active (ni en
     *  pause, ni terminée, ni « Un jour » sans date) ? Une tâche reportée à plus tard n'y est pas,
     *  une tâche reportée à aujourd'hui y est. Règle UNIQUE : le décompte de la tuile, la puce
     *  « Aujourd'hui » et son filtre l'utilisent tous, pour toujours afficher le même nombre. */
    fun isDueToday(task: Task, nowMillis: Long): Boolean =
        !task.isDisabled && !task.isOneShotDone &&
            !(task.recurrenceType == "ONE_SHOT" && task.targetDate == 0L) &&
            task.daysRemainingAt(nowMillis) <= 0

    // ── « Passer cette fois » ────────────────────────────────────────────────

    /** Passer une occurrence n'a de sens que pour une tâche récurrente active. */
    fun canSkip(task: Task): Boolean =
        task.recurrenceType != "ONE_SHOT" && !task.isDisabled &&
            !(task.recurrenceType == "DAYS" && task.intervalDays <= 0)

    /** Libellé à proposer : « cette semaine » / « ce mois-ci » quand la règle ne tombe qu'une fois
     *  par semaine / par mois, sinon « cette fois » (ex. lundi ET jeudi : on ne passe que lundi). */
    enum class SkipKind { WEEK, MONTH, ONCE }

    fun skipKind(task: Task): SkipKind = when {
        task.recurrenceType == "WEEKLY" && Integer.bitCount(task.weekDays) <= 1 -> SkipKind.WEEK
        task.recurrenceType == "MONTHLY" && Integer.bitCount(task.monthDays) <= 1 -> SkipKind.MONTH
        else -> SkipKind.ONCE
    }

    /**
     * La tâche après « Passer cette fois » : l'occurrence due (ou reportée) n'est pas faite, la tâche
     * saute à l'occurrence SUIVANTE de sa règle, sans ligne d'historique ni compteur (rien n'a été
     * fait). En retard de plusieurs périodes : prochaine occurrence après aujourd'hui.
     * Moyen : `lastDoneAt` reçoit la dernière occurrence « traitée », de sorte que [nextDueAt] donne
     * l'occurrence suivante ; `snoozedUntil` est effacé. On ne passe PAS par un report
     * (`snoozedUntil`) : la tâche garderait l'étiquette « Reporté » et perdrait son rappel avancé.
     * `null` si passer n'a pas de sens ([canSkip]).
     */
    fun skipOccurrence(task: Task, nowMillis: Long): Task? {
        if (!canSkip(task)) return null
        val due = task.effectiveDueAt
        // Jour de référence : l'occurrence passée, ou aujourd'hui si elle est déjà dépassée.
        val base = maxOf(DateLogic.startOfDay(due), DateLogic.startOfDay(nowMillis))
        if (task.recurrenceStartDay != null || task.recurrenceType == "YEARLY") {
            return task.copy(lastDoneAt = base, snoozedUntil = 0L)
        }
        val interval = fixedIntervalDays(task)
        val newLastDone = if (interval != null) {
            // Intervalle fixe : on garde le rythme (échéance + k × N) jusqu'à dépasser ce jour.
            var next = due
            do { next = DateLogic.addCalendarDays(next, interval) } while (DateLogic.startOfDay(next) <= base)
            DateLogic.addCalendarDays(next, -interval)
        } else {
            // Jours fixes (de la semaine / du mois) : nextDueAt = premier jour de la règle après `base`.
            base
        }
        return task.copy(lastDoneAt = newLastDone, snoozedUntil = 0L)
    }

    private fun fixedIntervalDays(task: Task): Int? = when {
        task.recurrenceType == "DAYS" -> task.intervalDays.takeIf { it > 0 }
        task.recurrenceType == "WEEKLY" && task.weekDays == 0 -> 7
        task.recurrenceType == "MONTHLY" && task.monthDays == 0 -> 30
        else -> null
    }

    /** Date à afficher dans le champ « Date d'échéance » du formulaire : pour une ponctuelle
     *  reportée, le jour du REPORT (celui que montrent la liste, le widget, le calendrier), pas la
     *  date d'origine — avant, le formulaire affichait encore l'ancienne date. */
    fun formDueDate(task: Task): Long =
        if (task.recurrenceType == "ONE_SHOT" && task.targetDate > 0L && !task.isOneShotDone && task.isSnoozed)
            DateLogic.startOfDay(task.localSnoozeDate)
        else task.localTargetDate

    /**
     * Normalise une tâche modifiée dans le formulaire avant enregistrement ([old] = version en base).
     * - Récurrente → ponctuelle : `lastDoneAt` (« fait pour la dernière fois ») n'est pas conservé,
     *   sinon la ponctuelle apparaît TERMINÉE dès l'enregistrement ([isOneShotDone]) ; report effacé.
     * - **Le report n'est effacé que si l'échéance elle-même change** : ponctuelle dont on choisit une
     *   autre date, récurrente dont la règle change (type, intervalle, jours). Modifier le titre, la
     *   note, la photo, la liste… le conserve. Avant, TOUT enregistrement l'effaçait sans rien dire :
     *   corriger la note d'une tâche reportée au 15 la ramenait au 12.
     * - Ponctuelle dont la date est laissée telle que le formulaire l'affichait ([formDueDate], donc
     *   le jour du report) : date d'origine et report conservés tels quels.
     */
    fun normalizeOnSave(old: Task?, updated: Task): Task {
        if (old == null) return updated
        val alarmSnooze = retainedAlarmSnooze(old, updated)
        if (old.recurrenceType != "ONE_SHOT" && updated.recurrenceType == "ONE_SHOT")
            return updated.copy(lastDoneAt = 0L, snoozedUntil = 0L, alarmSnoozedUntil = 0L)
        if (old.recurrenceType == "ONE_SHOT" && updated.recurrenceType == "ONE_SHOT") {
            return if (updated.targetDate == formDueDate(old))
                updated.copy(targetDate = old.targetDate, snoozedUntil = old.snoozedUntil, alarmSnoozedUntil = alarmSnooze)
            else updated.copy(snoozedUntil = 0L, alarmSnoozedUntil = 0L)
        }
        val ruleChanged = old.recurrenceType != updated.recurrenceType ||
            old.intervalDays != updated.intervalDays || old.weekDays != updated.weekDays ||
            old.monthDays != updated.monthDays || old.recurrenceStartDay != updated.recurrenceStartDay
        return updated.copy(
            snoozedUntil = if (ruleChanged) 0L else old.snoozedUntil,
            alarmSnoozedUntil = if (ruleChanged) 0L else alarmSnooze
        )
    }

    private fun retainedAlarmSnooze(old: Task, updated: Task): Long =
        old.alarmSnoozedUntil.takeUnless {
            updated.isDisabled || old.notifyHour != updated.notifyHour ||
                old.options.dueMinute != updated.options.dueMinute || old.options.delivery != updated.options.delivery
        } ?: 0L

    // Quick edits must not overwrite completion settings or the postponed date.
    fun applyReminderEdit(current: Task, edit: Task): Task {
        val updated = current.copy(
            notifyHour = edit.notifyHour,
            notifyAdvance = edit.notifyAdvance,
            options = edit.options.copy(
                archiveAfterDays = current.options.archiveAfterDays,
                trashOnCompletion = current.options.trashOnCompletion
            )
        )
        return updated.copy(alarmSnoozedUntil = retainedAlarmSnooze(current, updated))
    }
}
