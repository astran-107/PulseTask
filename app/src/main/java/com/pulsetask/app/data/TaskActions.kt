// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import android.content.Context
import androidx.room.withTransaction
import com.pulsetask.app.notification.AlarmSnooze
import com.pulsetask.app.notification.NotificationHelper
import com.pulsetask.app.notification.NotificationScheduler

/** Résultat d'un « Fait » réellement effectué : [before] = la tâche telle qu'elle était juste avant
 *  (état à restaurer par « Annuler »), [checkedItemIds] = articles de checklist cochés avant la remise à zéro. */
data class DoneResult(val before: Task, val checkedItemIds: List<Int>)

/** Résultat d'un « Passer » : la tâche [before] / [after], et les éléments de liste qui étaient
 *  cochés (décochés par « Passer », restaurés par « Annuler »). */
data class SkipResult(val before: Task, val after: Task, val checkedItemIds: List<Int>)

/**
 * Les actions « Fait / Reporter / Annuler / Supprimer » — **un seul endroit**, utilisé par le
 * ViewModel (liste, page d'actions) ET par le bouton de la notification
 * ([com.pulsetask.app.notification.NotificationActionReceiver]). Avant, la logique était écrite
 * deux fois et les deux copies divergeaient.
 *
 * Garanties : la lecture de la tâche, la garde « déjà fait » et toutes les écritures d'un « Fait »
 * se font dans UNE transaction Room (Room sérialise les transactions) — l'appli et la notification
 * ne peuvent plus créer deux lignes d'historique le même jour. Les fonctions sont `suspend` et ne
 * rendent la main qu'une fois tout écrit : l'appelant sait si l'action a RÉELLEMENT eu lieu.
 * Les notifications/préférences ne sont touchées qu'APRÈS le succès de la base. Une action
 * réussie retire aussi la notification déjà affichée pour la tâche (elle annonçait une échéance
 * qui n'est plus d'actualité) ; les « Annuler » ne la font pas réapparaître.
 * Le widget est rafraîchi par l'appelant.
 */
class TaskActions(private val context: Context, private val db: TaskDatabase) {

    private val taskDao = db.taskDao()
    private val historyDao = db.taskHistoryDao()
    private val checklistDao = db.checklistItemDao()

    /** Marque la tâche faite. `null` = rien n'a été fait (tâche disparue, récurrente déjà faite
     *  aujourd'hui, ponctuelle déjà terminée) : l'appelant ne doit alors proposer aucun « Annuler ». */
    suspend fun markDone(taskId: Int): DoneResult? {
        val result = db.withTransaction {
            val before = taskDao.getById(taskId)?.takeIf { it.archivedAt == 0L } ?: return@withTransaction null
            val recurring = before.recurrenceType != "ONE_SHOT"
            val now = System.currentTimeMillis()
            // Garde anti-doublon (sinon 2 lignes d'historique le même jour font planter le calendrier)
            if (recurring && historyDao.countForTaskSince(taskId, DateLogic.startOfDay(now)) > 0) return@withTransaction null
            if (!recurring && before.isOneShotDone) return@withTransaction null

            taskDao.update(before.copy(lastDoneAt = now, snoozedUntil = 0L, alarmSnoozedUntil = 0L).applyCompletionPolicy(now))
            var checked = emptyList<Int>()
            if (recurring) {
                historyDao.insert(TaskHistory(taskId = taskId, doneAt = now))
                historyDao.trimForTask(taskId, 6)
                // La liste repart vierge pour le prochain cycle (les cochés sont gardés pour « Annuler »)
                checked = checklistDao.getForTaskOnce(taskId).filter { it.isChecked }.map { it.id }
                checklistDao.uncheckAllForTask(taskId)
            }
            DoneResult(before, checked)
        } ?: return null

        AppPreference.incrementCompletedCount(context)
        NotificationHelper.dismiss(context, taskId)
        val after = taskDao.getById(taskId)
        if (after != null) {
            if (after.recurrenceType != "ONE_SHOT") NotificationScheduler.scheduleForTask(context, after)
            else NotificationScheduler.cancelForTask(context, result.before)
        }
        return result
    }

    /** Annule un « Fait » : restaure `lastDoneAt`/`snoozedUntil` d'avant (sur la tâche ACTUELLE, pour ne
     *  pas écraser une modification faite entre-temps), l'historique, les cases cochées et le compteur. */
    suspend fun undoMarkDone(
        taskId: Int,
        previousLastDoneAt: Long,
        previousSnoozedUntil: Long,
        checkedItemIds: List<Int>
    ) {
        val restored = db.withTransaction {
            val current = taskDao.getById(taskId) ?: return@withTransaction null
            if (current.recurrenceType == "ONE_SHOT" && !current.isOneShotDone) return@withTransaction null
            val updated = current.copy(archivedAt = 0L, inTrash = false, lastDoneAt = previousLastDoneAt, snoozedUntil = previousSnoozedUntil)
            taskDao.update(updated)
            if (current.recurrenceType != "ONE_SHOT") historyDao.deleteLatestForTask(taskId)
            if (checkedItemIds.isNotEmpty()) checklistDao.checkAll(checkedItemIds)
            updated
        } ?: return
        AppPreference.decrementCompletedCount(context)
        NotificationScheduler.scheduleForTask(context, restored)
    }

    /** « Passer cette fois » (règle : [TaskRules.skipOccurrence]) : la tâche saute à l'occurrence
     *  suivante, sans historique ni compteur. Sa liste repart vierge pour la prochaine fois, comme
     *  après « Fait » (choix de l'utilisateur) ; les éléments cochés sont gardés pour l'« Annuler ».
     *  `null` si passer n'a pas de sens. */
    suspend fun skip(taskId: Int): SkipResult? {
        val result = db.withTransaction {
            val before = taskDao.getById(taskId)?.takeIf { it.archivedAt == 0L } ?: return@withTransaction null
            val after = TaskRules.skipOccurrence(before, System.currentTimeMillis())
                ?.copy(alarmSnoozedUntil = 0L) ?: return@withTransaction null
            taskDao.update(after)
            val checked = checklistDao.getForTaskOnce(taskId).filter { it.isChecked }.map { it.id }
            checklistDao.uncheckAllForTask(taskId)
            SkipResult(before, after, checked)
        } ?: return null
        NotificationHelper.dismiss(context, taskId)
        NotificationScheduler.scheduleForTask(context, result.after)
        return result
    }

    /** Annule un « Passer » : remet `lastDoneAt`/`snoozedUntil` d'avant sur la tâche ACTUELLE et
     *  recoche les éléments qui l'étaient. */
    suspend fun undoSkip(taskId: Int, previousLastDoneAt: Long, previousSnoozedUntil: Long, checkedItemIds: List<Int>) {
        val restored = db.withTransaction {
            val current = taskDao.getById(taskId)?.takeIf { it.archivedAt == 0L } ?: return@withTransaction null
            if (checkedItemIds.isNotEmpty()) checklistDao.checkAll(checkedItemIds)
            current.copy(lastDoneAt = previousLastDoneAt, snoozedUntil = previousSnoozedUntil)
                .also { taskDao.update(it) }
        } ?: return
        NotificationScheduler.scheduleForTask(context, restored)
    }

    /** Tâche avant et après un report : « Annuler » restaure [before], lu en base (pas la copie
     *  qu'affichait l'écran, peut-être périmée : un « Fait » depuis la notification entre-temps). */
    class SnoozeResult(val before: Task, val after: Task)

    /** « Reporter N jours » (règle : [TaskRules.snoozeTarget]). `null` si le report n'a pas de sens
     *  pour la tâche. */
    suspend fun snooze(taskId: Int, days: Int): SnoozeResult? {
        return applySnooze(taskId) { task ->
            TaskRules.snoozeTarget(task, days, System.currentTimeMillis())
        }
    }

    /** « Reporter jusqu'au… » : refuse une date qui ne repousserait pas l'échéance ([TaskRules.isValidSnoozeDate]). */
    suspend fun snoozeUntil(taskId: Int, dateMillis: Long): SnoozeResult? {
        return applySnooze(taskId) { task ->
            dateMillis.takeIf { TaskRules.isValidSnoozeDate(task, it, System.currentTimeMillis()) }
        }
    }

    suspend fun snoozeAlarm(taskId: Int, minutes: Int, requestedAt: Long) {
        val updated = db.withTransaction {
            val current = taskDao.getById(taskId)?.takeIf { it.archivedAt == 0L } ?: return@withTransaction null
            val snoozed = AlarmSnooze.apply(current, minutes, requestedAt) ?: return@withTransaction null
            taskDao.update(snoozed)
            snoozed
        } ?: return
        NotificationScheduler.scheduleForTask(context, updated)
    }

    private suspend fun applySnooze(taskId: Int, targetFor: (Task) -> Long?): SnoozeResult? {
        val result = db.withTransaction {
            val current = taskDao.getById(taskId)?.takeIf { it.archivedAt == 0L } ?: return@withTransaction null
            val target = targetFor(current) ?: return@withTransaction null
            val updated = current.copy(targetDate = current.localTargetDate, dateZone = java.time.ZoneId.systemDefault().id,
                snoozedUntil = target, alarmSnoozedUntil = 0L)
            taskDao.update(updated)
            SnoozeResult(current, updated)
        } ?: return null
        NotificationHelper.dismiss(context, taskId)
        taskDao.getById(taskId)?.let { NotificationScheduler.scheduleForTask(context, it) }
        return result
    }

    suspend fun deleteTask(task: Task): Task? {
        val moved = db.withTransaction {
            val current = taskDao.getById(task.id)?.takeIf { it.archivedAt == 0L } ?: return@withTransaction null
            current.copy(archivedAt = System.currentTimeMillis(), inTrash = true).also { taskDao.update(it) }
        } ?: return null
        NotificationScheduler.cancelForTask(context, moved)
        NotificationHelper.dismiss(context, task.id)
        return moved
    }
}
