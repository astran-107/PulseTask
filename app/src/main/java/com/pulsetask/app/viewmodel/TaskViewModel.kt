// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.viewmodel

import android.app.Application
import androidx.core.content.edit
import com.pulsetask.app.data.ArchiveWorker
import com.pulsetask.app.data.ArchiveStore
import com.pulsetask.app.data.TaskOptions
import com.pulsetask.app.data.applyCompletionPolicy
import com.pulsetask.app.data.TrashRetention
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.pulsetask.app.R
import com.pulsetask.app.backup.BackupManager
import com.pulsetask.app.backup.BackupSettings
import com.pulsetask.app.backup.ImportPreview
import com.pulsetask.app.backup.InvalidBackupException
import com.pulsetask.app.data.AppPreference
import com.pulsetask.app.data.AttachmentPaths
import com.pulsetask.app.data.AttachmentStorage
import com.pulsetask.app.data.ChecklistItem
import com.pulsetask.app.data.FrequentIcons
import com.pulsetask.app.data.QrCodes
import com.pulsetask.app.data.SharedText
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.data.TaskActions
import com.pulsetask.app.data.TaskDraft
import com.pulsetask.app.data.TaskTransfer
import com.pulsetask.app.data.TaskHistory
import com.pulsetask.app.data.TaskRepository
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.data.effectiveDueAt
import com.pulsetask.app.notification.NotificationHelper
import com.pulsetask.app.notification.AlarmSettings
import com.pulsetask.app.notification.NotificationPreference
import com.pulsetask.app.notification.NotificationScheduler
import com.pulsetask.app.ui.theme.AppTheme
import com.pulsetask.app.ui.theme.ThemePreference
import com.pulsetask.app.widget.PulseTaskWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class UndoItem(
    val task: Task,
    val previousLastDoneAt: Long,
    // Articles cochés juste avant le « Fait » (qui remet la checklist à zéro) : restaurés si annulé.
    val checkedItemIds: List<Int> = emptyList(),
    val addedAt: Long = System.currentTimeMillis()
)

/** « Passer cette fois » annulable : [before] = la tâche avant (à restaurer), [nextDue] = la
 *  nouvelle échéance, affichée dans le message. */
data class SkipUndoItem(
    val before: Task,
    val nextDue: Long,
    // Éléments de liste cochés juste avant « Passer » (qui décoche tout) : recochés si annulé.
    val checkedItemIds: List<Int> = emptyList(),
    val addedAt: Long = System.currentTimeMillis(),
    // Même annulation pour un report : seul le message change.
    val snoozed: Boolean = false
)

data class DeleteUndoItem(
    val task: Task,
    val addedAt: Long = System.currentTimeMillis()
)

// Âge minimal d'une photo non référencée avant suppression au démarrage (cf. PhotoSizing.orphans).
private const val ORPHAN_MIN_AGE_MS = 24 * 60 * 60 * 1000L

class TaskViewModel(application: Application) : AndroidViewModel(application) {

    private val db          = TaskDatabase.getInstance(application)
    private val repository  = TaskRepository(db.taskDao())
    private val historyDao  = db.taskHistoryDao()
    private val checklistDao = db.checklistItemDao()
    // « Fait / Reporter / Annuler / Supprimer » : logique partagée avec le bouton de la notification
    private val actions     = TaskActions(application, db)

    private fun startOfToday(): Long = java.time.LocalDate.now()
        .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun startOfDayFlow(): Flow<Long> = callbackFlow {
        val context = getApplication<Application>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(startOfToday())
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(startOfToday())
        awaitClose { context.unregisterReceiver(receiver) }
    }

    val currentDay: StateFlow<Long> = startOfDayFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), startOfToday())

    val tasks: StateFlow<List<Task>?> = repository.tasksForDay(currentDay)
        .stateIn(
            scope          = viewModelScope,
            started        = SharingStarted.WhileSubscribed(5_000),
            initialValue   = null
        )

    // IDs des tâches déjà réalisées aujourd'hui (récurrentes) → ✓ désactivé jusqu'à demain
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val doneTodayIds: StateFlow<Set<Int>> =
        currentDay
            .flatMapLatest { since -> historyDao.getTaskIdsDoneSince(since) }
            .map { it.toSet() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    // Libellés des éléments de liste par tâche : la recherche de la liste porte aussi sur eux
    val checklistLabels: StateFlow<Map<Int, List<String>>> =
        checklistDao.getLabels()
            .map { items -> items.groupBy({ it.taskId }, { it.label }) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch {
            ArchiveWorker.schedule(getApplication())
            withContext(Dispatchers.IO) {
                ArchiveStore(getApplication(), db).clean()
                val app = getApplication<Application>()
                val all = db.taskDao().getAllTasksOnce()
                // Photos que plus aucune tâche ne référence (formulaire abandonné par un plantage,
                // appli tuée pendant un import, anciennes versions…). Délai de 24 h : protège une photo
                // pas encore enregistrée ou en cours d'écriture par l'appareil photo.
                AttachmentStorage.deleteOrphans(app, db.taskDao().referencedPhotos().toSet(), ORPHAN_MIN_AGE_MS)
                // Rappels remis en cohérence sans rien perdre (fuseau changé appli fermée, restauration
                // de la sauvegarde Android…) : cf. NotificationScheduler.resyncAll.
                NotificationScheduler.resyncAll(app, all)
            }
        }
    }

    // ── Filtre catégorie (affichage seul, en mémoire) ────────────────────────
    // null = « Toutes ». Non persisté : repart à « Toutes » à froid, survit
    // rotation/navigation. N'affecte ni notifications, ni widget, ni échéances.
    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    /** Choisir une catégorie, ou « Toutes » (null), quitte aussi le filtre « Aujourd'hui » :
     *  un seul filtre à la fois. */
    fun setCategoryFilter(iconKey: String?) {
        _selectedCategory.value = iconKey
        _todayFilter.value = false
    }

    // ── Filtre « Aujourd'hui » (en retard + du jour, règle TaskRules.isDueToday) ──
    // Même vie que le filtre catégorie (en mémoire, « Toutes » à froid), exclusif avec lui.
    private val _todayFilter = MutableStateFlow(false)
    val todayFilter: StateFlow<Boolean> = _todayFilter.asStateFlow()

    fun setTodayFilter(on: Boolean) {
        _todayFilter.value = on
        if (on) _selectedCategory.value = null
    }

    /** Ouverture depuis la tuile ou le titre du widget : la liste s'ouvre sur « Aujourd'hui »
     *  s'il y a des tâches en retard ou du jour, sinon sur « Toutes » (ouverture normale). */
    fun openTodayIfAny() {
        viewModelScope.launch {
            val all = db.taskDao().getAllTasksOnce()
            val now = System.currentTimeMillis()
            if (all.any { TaskRules.isDueToday(it, now) }) setTodayFilter(true)
            else setCategoryFilter(null)
        }
    }

    val archive = db.taskDao().archive()

    fun restoreArchived(id: Int, trash: Boolean = false) {
        viewModelScope.launch {
            val restored = ArchiveStore(getApplication(), db).restore(id, trash) ?: return@launch
            NotificationScheduler.scheduleForTask(getApplication(), restored)
            doUpdateWidget()
        }
    }

    fun trashArchived(id: Int) {
        viewModelScope.launch { ArchiveStore(getApplication(), db).trashArchived(id) }
    }

    fun deleteArchived(id: Int) {
        viewModelScope.launch(Dispatchers.IO) { ArchiveStore(getApplication(), db).delete(id) }
    }

    fun historyForTask(taskId: Int): Flow<List<TaskHistory>> = historyDao.getForTask(taskId)

    suspend fun getTaskById(id: Int): Task? = repository.getById(id)
    suspend fun getChecklist(taskId: Int): List<ChecklistItem> = checklistDao.getForTaskOnce(taskId)

    fun checklistFlow(taskId: Int): Flow<List<ChecklistItem>> = checklistDao.getForTask(taskId)

    fun setChecklistItemChecked(item: ChecklistItem, checked: Boolean) {
        viewModelScope.launch { checklistDao.setChecked(item.id, checked) }
    }

    /** Ajout rapide depuis la page d'actions (écrit tout de suite, sans passer par le formulaire). */
    fun addChecklistItems(taskId: Int, labels: List<String>) {
        // Liste collée depuis un message (« - Lait ») : sans son signe de liste.
        val cleaned = labels.map { SharedText.stripItemMarker(it) }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            var position = checklistDao.maxPosition(taskId) + 1
            cleaned.forEach { checklistDao.insert(ChecklistItem(taskId = taskId, label = it, position = position++)) }
        }
    }

    // ── Pile d'annulation partagée (liste + page d'actions widget) ───────────
    private val _undoItems = MutableStateFlow<List<UndoItem>>(emptyList())
    val undoItems: StateFlow<List<UndoItem>> = _undoItems.asStateFlow()

    // Id (pas juste un booléen) de la tâche qui vient d'être créée → MainScreen remonte la
    // liste en haut à son retour, sinon la nouvelle tâche peut atterrir hors de l'écran (tri
    // par échéance). L'id (et pas un simple flag) sert à attendre que `tasks` (Flow Room, async)
    // contienne vraiment la nouvelle tâche avant de scroller — sinon on scrolle sur les données
    // d'avant l'insertion (race : le flag peut passer à true avant que le Flow ne se mette à
    // jour), et le vrai réarrangement de la liste qui suit ne redéclenche plus rien.
    private val _justAddedTaskId = MutableStateFlow<Int?>(null)
    val justAddedTaskId: StateFlow<Int?> = _justAddedTaskId.asStateFlow()

    fun consumeJustAddedTask() { _justAddedTaskId.value = null }

    // Tâche tout juste modifiée (version ENREGISTRÉE) → MainScreen va jusqu'à sa carte et la met en
    // évidence, une fois que `tasks` contient exactement cette version (même précaution que ci-dessus).
    private val _justEditedTask = MutableStateFlow<Task?>(null)
    val justEditedTask: StateFlow<Task?> = _justEditedTask.asStateFlow()

    fun consumeJustEditedTask() { _justEditedTask.value = null }

    /** Tâche validée, reportée ou passée : la base est déjà à jour, mais la liste la montre encore
     *  telle qu'elle était le temps de son fondu ([before], à sa place d'origine). */
    class LeavingTask(val before: Task, val done: Boolean)
    private val _leavingTasks = MutableStateFlow<Map<Int, LeavingTask>>(emptyMap())
    val leavingTasks: StateFlow<Map<Int, LeavingTask>> = _leavingTasks.asStateFlow()

    private companion object { const val LEAVING_MAX_MS = 3_000L }

    /** Rang des tâches juste avant le fondu : départage celles qui ont la même échéance. */
    var leavingOrder: Map<Int, Int> = emptyMap()
        private set

    /** Faux si la carte est déjà en train de partir (double appui). Seule la liste termine le fondu
     *  ([finishLeaving]) : si elle n'est pas affichée (action faite depuis le calendrier), ou si une
     *  carte repart pendant la fin de son fondu précédent, l'entrée restait, et chaque « Fait »,
     *  « Reporter » ou « Passer » suivant sur la tâche était refusé sans un mot. Filet : elle est
     *  retirée au bout de [LEAVING_MAX_MS] (le fondu complet dure environ 1,3 s). */
    private fun beginLeaving(task: Task, done: Boolean): Boolean {
        if (task.id in _leavingTasks.value) return false
        if (_leavingTasks.value.isEmpty()) {
            leavingOrder = tasks.value.orEmpty().withIndex().associate { (index, t) -> t.id to index }
        }
        val entry = LeavingTask(task, done)
        _leavingTasks.value = _leavingTasks.value + (task.id to entry)
        viewModelScope.launch {
            delay(LEAVING_MAX_MS)
            if (_leavingTasks.value[task.id] === entry) finishLeaving(task.id)
        }
        return true
    }

    fun finishLeaving(taskId: Int) { _leavingTasks.value = _leavingTasks.value - taskId }

    /** Marque la tâche faite et propose « Annuler » — seulement si le « Fait » a réellement eu lieu
     *  (avant : un « Fait » abandonné, car déjà fait aujourd'hui, proposait quand même un « Annuler »
     *  qui annulait une réalisation précédente). */
    fun markDoneWithUndo(task: Task) {
        if (!beginLeaving(task, done = true)) return
        viewModelScope.launch {
            val done = actions.markDone(task.id)
            if (done == null) { finishLeaving(task.id); return@launch }
            _undoItems.value = listOf(UndoItem(done.before, done.before.lastDoneAt, done.checkedItemIds)) + _undoItems.value
            doUpdateWidget()
        }
    }

    fun performUndo(item: UndoItem) {
        finishLeaving(item.task.id)
        undoMarkDone(item.task, item.previousLastDoneAt, item.checkedItemIds)
        _undoItems.value = _undoItems.value - item
    }

    fun dismissUndo(item: UndoItem) {
        _undoItems.value = _undoItems.value - item
    }

    // ── « Passer cette fois » (même principe, pile séparée) ──────────────────
    private val _skipUndoItems = MutableStateFlow<List<SkipUndoItem>>(emptyList())
    val skipUndoItems: StateFlow<List<SkipUndoItem>> = _skipUndoItems.asStateFlow()

    /** Passe l'occurrence due d'une tâche récurrente (cf. TaskRules.skipOccurrence) et propose
     *  « Annuler » — seulement si quelque chose a réellement changé. */
    fun skipWithUndo(task: Task) {
        if (!beginLeaving(task, done = false)) return
        viewModelScope.launch {
            val skipped = actions.skip(task.id)
            if (skipped == null) { finishLeaving(task.id); return@launch }
            _skipUndoItems.value = listOf(
                SkipUndoItem(skipped.before, skipped.after.effectiveDueAt, skipped.checkedItemIds)
            ) + _skipUndoItems.value
            doUpdateWidget()
        }
    }

    fun performSkipUndo(item: SkipUndoItem) {
        finishLeaving(item.before.id)
        _skipUndoItems.value = _skipUndoItems.value - item
        viewModelScope.launch {
            actions.undoSkip(item.before.id, item.before.lastDoneAt, item.before.snoozedUntil, item.checkedItemIds)
            doUpdateWidget()
        }
    }

    fun dismissSkipUndo(item: SkipUndoItem) {
        _skipUndoItems.value = _skipUndoItems.value - item
    }

    private val _deleteUndoItems = MutableStateFlow<List<DeleteUndoItem>>(emptyList())
    val deleteUndoItems: StateFlow<List<DeleteUndoItem>> = _deleteUndoItems.asStateFlow()

    fun deleteTaskWithUndo(task: Task) {
        viewModelScope.launch {
            val moved = actions.deleteTask(task) ?: return@launch
            _deleteUndoItems.value = listOf(DeleteUndoItem(moved)) + _deleteUndoItems.value
            doUpdateWidget()
        }
    }

    fun performDeleteUndo(item: DeleteUndoItem) {
        _deleteUndoItems.value = _deleteUndoItems.value - item
        viewModelScope.launch {
            val restored = db.withTransaction {
                val current = db.taskDao().getById(item.task.id) ?: return@withTransaction null
                if (!current.inTrash || current.archivedAt != item.task.archivedAt) return@withTransaction null
                current.copy(archivedAt = 0, inTrash = false).also { db.taskDao().update(it) }
            } ?: return@launch
            NotificationScheduler.scheduleForTask(getApplication(), restored)
            doUpdateWidget()
        }
    }

    fun dismissDeleteUndo(item: DeleteUndoItem) {
        _deleteUndoItems.value = _deleteUndoItems.value - item
    }

    // ── Tâche reçue d'un partage (« Partager vers PulseTask ») ───────────────────────────
    // Préparée ici (photo copiée hors du thread principal) ; MainActivity ouvre alors le formulaire
    // de création, qui la lit. Gardée jusqu'au partage suivant : le formulaire peut être composé
    // plusieurs fois. Le ViewModel survit à une rotation.
    private var receivedDraft: TaskDraft? = null
    private val _openSharedForm = MutableStateFlow(false)
    val openSharedForm: StateFlow<Boolean> = _openSharedForm.asStateFlow()

    fun receiveShare(text: String?, subject: String?, imageUri: Uri?) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            // Un QR code de tâche PulseTask (son texte, ou son image reçue par messagerie) : transfert
            // complet. Sinon, partage ordinaire (texte et photo jointe).
            if (TaskTransfer.isTransfer(text) && openTransfer(TaskTransfer.decode(text))) return@launch
            if (imageUri != null && openTransferImage(imageUri)) return@launch
            val photo = imageUri?.let { withContext(Dispatchers.IO) { AttachmentStorage.copyFromUri(app, it) } }
            val draft = SharedText.parse(text.orEmpty(), subject).copy(attachmentFileName = photo)
            if (draft.isEmpty) return@launch
            receivedDraft = draft
            _openSharedForm.value = true
        }
    }

    fun receivedDraft(): TaskDraft? = receivedDraft

    /** Message d'un transfert par QR code, affiché par MainActivity quel que soit l'écran. */
    sealed interface TransferMessage {
        data class TooNew(val appVersion: String) : TransferMessage
        data object NotFound : TransferMessage
    }
    private val _transferMessage = MutableStateFlow<TransferMessage?>(null)
    val transferMessage: StateFlow<TransferMessage?> = _transferMessage.asStateFlow()
    fun transferMessageShown() { _transferMessage.value = null }

    /** Ouvre le formulaire rempli par un QR code de tâche, ou annonce qu'il faut se mettre à jour.
     *  `false` si ce n'est pas un QR code de tâche PulseTask. */
    private fun openTransfer(result: TaskTransfer.Result): Boolean = when (result) {
        is TaskTransfer.Result.Ok -> {
            receivedDraft = result.draft
            _openSharedForm.value = true
            true
        }
        is TaskTransfer.Result.TooNew -> {
            _transferMessage.value = TransferMessage.TooNew(result.appVersion)
            true
        }
        TaskTransfer.Result.Invalid -> false
    }

    /** QR code de tâche dans l'image [uri], avec la photo de la tâche découpée sous le code (une
     *  seule prise de vue suffit, cf. QrCardLayout). `false` si l'image n'en contient pas. */
    private suspend fun openTransferImage(uri: Uri): Boolean {
        val app = getApplication<Application>()
        val read = withContext(Dispatchers.IO) { QrCodes.read(app, uri) } ?: return false
        if (!TaskTransfer.isTransfer(read.text)) return false
        val result = TaskTransfer.decode(read.text)
        if (result is TaskTransfer.Result.Ok && result.draft.photoExpected && result.draft.photoAspect > 0f) {
            val photo = withContext(Dispatchers.IO) {
                QrCodes.extractPhoto(read, result.draft.photoAspect)?.let { AttachmentStorage.saveBitmap(app, it) }
            }
            // Photo mal cadrée : tâche reçue sans elle, le formulaire invite à la reprendre.
            if (photo != null) {
                return openTransfer(TaskTransfer.Result.Ok(result.draft.copy(attachmentFileName = photo, photoExpected = false)))
            }
        }
        return openTransfer(result)
    }

    /** « Scanner un QR code » : photo prise ([tempFile], supprimé ensuite) ou image choisie. */
    fun scanQrImage(uri: Uri, tempFile: File? = null) {
        viewModelScope.launch {
            val found = openTransferImage(uri)
            tempFile?.delete()
            if (!found) _transferMessage.value = TransferMessage.NotFound
        }
    }

    fun sharedFormOpened() { _openSharedForm.value = false }

    /**
     * Catégories des dernières créations, pour la rangée « Fréquentes » du formulaire (cf.
     * FrequentIcons). Première fois sur un appareil qui a déjà des tâches : déduites de ses tâches.
     */
    fun creationIconHistory(): List<String> {
        val app = getApplication<Application>()
        AppPreference.getRecentCreationIcons(app)?.let { return it }
        val seed = FrequentIcons.seedFrom(tasks.value.orEmpty())
        if (seed.isNotEmpty()) AppPreference.setRecentCreationIcons(app, seed)
        return seed
    }

    fun addTask(
        title: String,
        intervalDays: Int,
        iconKey: String,
        note: String = "",
        recurrenceType: String = "DAYS",
        weekDays: Int = 0,
        monthDays: Int = 0,
        isDisabled: Boolean = false,
        targetDate: Long = 0L,
        notifyHour: Int = -1,
        notifyAdvance: String = "",
        attachmentFileName: String? = null,
        checklist: List<ChecklistItem> = emptyList(),
        // Tâche récurrente reçue par QR code : sa prochaine échéance est celle de l'expéditeur.
        firstDueAt: Long = 0L,
        recurrenceStartDay: Long? = null,
        options: TaskOptions = TaskOptions()
    ) {
        // Historique de la rangée « Fréquentes » (lu avant l'insertion : l'amorçage éventuel part
        // des tâches déjà là, la nouvelle s'ajoute ensuite une seule fois).
        val app = getApplication<Application>()
        AppPreference.setRecentCreationIcons(app, FrequentIcons.record(creationIconHistory(), iconKey))
        viewModelScope.launch {
            val newTask = Task(
                title          = title,
                intervalDays   = intervalDays,
                lastDoneAt     = when {
                    recurrenceType == "ONE_SHOT" -> 0L
                    recurrenceStartDay != null -> 0L
                    firstDueAt > 0L -> TaskTransfer.lastDoneForFirstDue(recurrenceType, intervalDays, weekDays, monthDays, firstDueAt)
                    else -> System.currentTimeMillis()
                },
                iconKey        = iconKey,
                note           = note,
                recurrenceType = recurrenceType,
                weekDays       = weekDays,
                monthDays      = monthDays,
                isDisabled     = isDisabled,
                targetDate     = targetDate,
                dateZone = java.time.ZoneId.systemDefault().id,
                options = options,
                notifyHour     = notifyHour,
                notifyAdvance  = notifyAdvance,
                attachmentFileName = attachmentFileName,
                recurrenceStartDay = recurrenceStartDay
            )
            val id = repository.insert(newTask)
            if (checklist.isNotEmpty()) checklistDao.replaceForTask(id.toInt(), checklist)
            NotificationScheduler.scheduleForTask(getApplication(), newTask.copy(id = id.toInt()))
            doUpdateWidget()
            _justAddedTaskId.value = id.toInt()
        }
    }

    /** [checklist] : nouvelle liste complète de la tâche (remplace l'existante) ; null = ne
     *  pas toucher à la checklist (mises à jour qui ne viennent pas du formulaire). */
    fun updateReminder(edit: Task) {
        viewModelScope.launch {
            val (old, saved) = db.withTransaction {
                val current = repository.getById(edit.id)?.takeIf {
                    it.archivedAt == 0L && !it.isDisabled && !(it.recurrenceType == "ONE_SHOT" && it.lastDoneAt > 0)
                } ?: return@withTransaction null
                val next = TaskRules.applyReminderEdit(current, edit)
                repository.update(next)
                current to next
            } ?: return@launch
            if (saved.alarmSnoozedUntil == 0L) NotificationHelper.dismiss(getApplication(), saved.id)
            NotificationScheduler.scheduleForTask(getApplication(), saved, old)
            doUpdateWidget()
        }
    }

    fun updateTask(task: Task, checklist: List<ChecklistItem>? = null) {
        viewModelScope.launch {
            val (old, taskToSave) = db.withTransaction {
                val current = repository.getById(task.id) ?: return@withTransaction null
                if (current.archivedAt != 0L) return@withTransaction null
                val normalized = TaskRules.normalizeOnSave(current, task.copy(lastDoneAt = current.lastDoneAt))
                val dated = if (normalized.recurrenceType == "ONE_SHOT" &&
                    (current.recurrenceType != "ONE_SHOT" || task.targetDate != TaskRules.formDueDate(current))) {
                    normalized.copy(dateZone = java.time.ZoneId.systemDefault().id)
                } else if (normalized.recurrenceType != "ONE_SHOT" &&
                    normalized.recurrenceStartDay == null && normalized.lastDoneAt == 0L) {
                    normalized.copy(lastDoneAt = System.currentTimeMillis())
                } else normalized
                val saved = dated.applyCompletionPolicy(System.currentTimeMillis())
                repository.update(saved)
                checklist?.let { checklistDao.replaceForTask(task.id, it) }
                current to saved
            } ?: return@launch
            if (old.options.delivery != taskToSave.options.delivery || old.notifyHour != taskToSave.notifyHour ||
                old.options.dueMinute != taskToSave.options.dueMinute || old.effectiveDueAt != taskToSave.effectiveDueAt || (taskToSave.isDisabled && !old.isDisabled)) {
                NotificationHelper.dismiss(getApplication(), task.id)
            }
            NotificationScheduler.scheduleForTask(getApplication(), taskToSave, old)
            old.attachmentFileName?.takeIf { it != taskToSave.attachmentFileName }?.let { oldName ->
                withContext(Dispatchers.IO) {
                    ArchiveStore(getApplication(), db).releasePhoto(oldName)
                }
            }
            doUpdateWidget()
            _justEditedTask.value = taskToSave
        }
    }

    /** Duplique une tâche (titre suffixé) et rappelle [onCreated] avec le nouvel id
     *  pour que l'écran d'édition puisse basculer dessus. Pas d'historique copié :
     *  la copie démarre comme une tâche à part entière. */
    fun duplicateTask(task: Task, onCreated: (Int) -> Unit) {
        viewModelScope.launch {
            // Fichier dupliqué à part (jamais le même que l'original) : sinon supprimer ou
            // remplacer la photo de l'une des deux tâches effacerait aussi celle de l'autre.
            val duplicatedAttachment = task.attachmentFileName?.let { name ->
                withContext(Dispatchers.IO) { AttachmentStorage.duplicate(getApplication(), name) }
            }
            val copy = task.copy(
                id           = 0,
                title        = getApplication<Application>().getString(R.string.duplicate_title_format, task.title),
                // Une copie d'une tâche ponctuelle repart non réalisée, même si l'originale l'était.
                lastDoneAt   = if (task.recurrenceType == "ONE_SHOT") 0L else task.lastDoneAt,
                snoozedUntil = 0L,
                alarmSnoozedUntil = 0L,
                attachmentFileName = duplicatedAttachment
            )
            val newId = repository.insert(copy).toInt()
            // Articles copiés, tous décochés : la copie repart comme une liste neuve.
            val copiedItems = checklistDao.getForTaskOnce(task.id).map { it.copy(isChecked = false) }
            if (copiedItems.isNotEmpty()) checklistDao.replaceForTask(newId, copiedItems)
            NotificationScheduler.scheduleForTask(getApplication(), copy.copy(id = newId))
            doUpdateWidget()
            onCreated(newId)
        }
    }

    /** « Reporter N jours » : décale l'échéance de N jours (règle : [TaskRules.snoozeTarget]). */
    fun snooze(task: Task, days: Int) {
        if (!beginLeaving(task, done = false)) return
        viewModelScope.launch {
            val result = actions.snooze(task.id, days)
            if (result != null) offerSnoozeUndo(result.before, result.after) else finishLeaving(task.id)
        }
    }

    fun snoozeUntil(task: Task, dateMillis: Long) {
        if (!beginLeaving(task, done = false)) return
        viewModelScope.launch {
            val result = actions.snoozeUntil(task.id, dateMillis)
            if (result != null) offerSnoozeUndo(result.before, result.after) else finishLeaving(task.id)
        }
    }

    /** Un report se défait comme « Passer » : on remet l'échéance d'avant et ses rappels. */
    private suspend fun offerSnoozeUndo(before: Task, after: Task) {
        _skipUndoItems.value = listOf(SkipUndoItem(before, after.effectiveDueAt, snoozed = true)) + _skipUndoItems.value
        doUpdateWidget()
    }

    // ── Export d'une sauvegarde ──────────────────────────────────────────────

    /** Écrit la sauvegarde (zip : JSON + photos) dans [uri], hors du thread principal. Tout est lu
     *  en base AU MOMENT d'écrire, pas au clic sur « Exporter » : avant, l'écran gardait un
     *  instantané le temps du choix du fichier ; si le système détruisait l'activité pendant ce
     *  choix, l'instantané était perdu et l'export écrivait une sauvegarde VIDE, sans erreur.
     *  [onResult] (réussite ou non) arrive sur le thread principal une fois l'écriture terminée. */
    fun exportBackup(uri: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val ok = withContext(Dispatchers.IO) {
                try {
                    val defaults = AlarmSettings.read(ctx)
                    val allTasks = db.taskDao().includingArchive()
                    val json = BackupManager.exportToJson(
                        allTasks,
                        historyDao.getAll(),
                        checklist = checklistDao.getAll(),
                        settings = BackupSettings(
                            theme          = ThemePreference.get(ctx).name,
                            alarmSound = defaults.sound,
                            alarmVibrate = defaults.vibrate,
                            alarmMinutes = defaults.minutes,
                            alarmSnooze = AlarmSettings.snoozeMinutes(ctx),
                            trashDays = TrashRetention.days(ctx),
                            notifyHour     = NotificationPreference.getHour(ctx),
                            notifyAdvance  = NotificationPreference.getAdvance(ctx),
                            retentionDays  = AppPreference.getRetentionDays(ctx),
                            completedCount = AppPreference.getCompletedCount(ctx),
                            completedSince = AppPreference.getCompletedSince(ctx)
                        )
                    )
                    val attachments = allTasks.mapNotNull { it.attachmentFileName }.distinct()
                        .mapNotNull { name -> runCatching { name to AttachmentStorage.fileFor(ctx, name) }.getOrNull() }
                    ctx.contentResolver.openOutputStream(uri)?.use {
                        BackupManager.writeExportZip(json, attachments, it)
                    } != null
                } catch (e: Exception) {
                    false
                }
            }
            if (ok) AppPreference.setLastExportNow(ctx)   // remet à zéro le rappel de sauvegarde
            onResult(ok)
        }
    }

    // ── Import d'une sauvegarde ──────────────────────────────────────────────
    // En deux temps pour ne rien casser : (1) prepareImport copie le fichier choisi dans le cache
    // (en flux, hors thread principal) et le valide ; (2) importBackup, après confirmation de
    // l'utilisateur, fait l'import — atomique : tout ou rien (cf. importBackup).

    // Sauvegarde préparée, en attente de confirmation. Tenue ICI (et pas par l'écran) : une rotation
    // pendant la préparation ou devant le dialogue de confirmation ne la perd plus.
    private val _pendingImport = MutableStateFlow<ImportPreview?>(null)
    val pendingImport: StateFlow<ImportPreview?> = _pendingImport.asStateFlow()

    /** Copie [uri] dans le cache, lit et valide le JSON. Aucune donnée n'est modifiée. Réussite :
     *  [pendingImport] reçoit l'aperçu (l'écran affiche la confirmation) ; échec : [onError] sur le
     *  thread principal. Le fichier temporaire est supprimé par [discardImport] ou [importBackup]. */
    fun prepareImport(uri: Uri, onError: (Throwable) -> Unit) {
        _pendingImport.value = null
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val ctx = getApplication<Application>()
                    // Reliquats d'un import précédent interrompu (process tué entre le choix et la confirmation)
                    ctx.cacheDir.listFiles { f -> f.name.startsWith("import-") }?.forEach { it.delete() }
                    val tmp = File(ctx.cacheDir, "import-${System.currentTimeMillis()}.tmp")
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { BackupManager.copyLimited(input, it, BackupManager.MAX_ARCHIVE_BYTES) }
                        } ?: throw InvalidBackupException("Fichier illisible")
                        val backup = BackupManager.importFromJson(BackupManager.readImportJson(tmp))
                        ImportPreview(tmp, backup.tasks.size)
                    } catch (e: Exception) {
                        tmp.delete()
                        throw e
                    }
                }
            }
            result.onSuccess { _pendingImport.value = it }.onFailure(onError)
        }
    }

    fun discardImport() {
        val preview = _pendingImport.value ?: return
        _pendingImport.value = null
        viewModelScope.launch(Dispatchers.IO) { preview.archive.delete() }
    }

    /** Importe la sauvegarde préparée. Ordre voulu : (1) tout est relu et validé AVANT de toucher
     *  quoi que ce soit ; (2) les photos sont extraites (nouveaux fichiers seulement, jamais
     *  supprimés avant la fin) ; (3) la base est remplacée dans UNE transaction Room — en cas
     *  d'erreur, rien n'a changé et les photos créées sont retirées ; (4) seulement après le
     *  succès : annulation des anciens rappels, suppression des photos des tâches remplacées
     *  (sauf celles que l'import vient de restaurer — mêmes noms sur le même téléphone),
     *  réglages, reprogrammation des rappels. [onResult] reçoit le thème restauré (ou null) sur
     *  le thread principal, une fois l'import réellement terminé. */
    fun importBackup(onResult: (Result<AppTheme?>) -> Unit) {
        val preview = _pendingImport.value ?: return
        _pendingImport.value = null
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { doImportBackup(preview.archive) }
            }
            preview.archive.delete()
            onResult(result)
        }
    }

    private suspend fun doImportBackup(archive: File): AppTheme? {
        val ctx = getApplication<Application>()
        val backup = BackupManager.importFromJson(BackupManager.readImportJson(archive), AlarmSettings.legacyMode(ctx))
        val attachmentsDir = AttachmentStorage.dir(ctx)

        val wanted = backup.tasks.mapNotNull { it.attachmentFileName }.toSet()
        val extraction = BackupManager.extractAttachments(archive, wanted, attachmentsDir)

        val oldTasks = db.taskDao().includingArchive()
        val inserted = mutableListOf<Task>()
        try {
            db.withTransaction {
                repository.deleteAll()
                historyDao.deleteAll()
                checklistDao.deleteAll()
                val idMap = mutableMapOf<Int, Int>() // originalId → newId
                backup.tasks.forEach { exportedTask ->
                    // Photo absente de l'archive (et du téléphone) : la tâche est importée sans photo
                    val photo = exportedTask.attachmentFileName
                        ?.takeIf { AttachmentPaths.resolveInside(attachmentsDir, it).exists() }
                    val newId = repository.insert(exportedTask.copy(id = 0, attachmentFileName = photo)).toInt()
                    if (exportedTask.id > 0) idMap[exportedTask.id] = newId
                    inserted += exportedTask.copy(id = newId, attachmentFileName = photo)
                }
                backup.history.forEach { entry ->
                    val newTaskId = idMap[entry.taskId] ?: return@forEach
                    historyDao.insert(entry.copy(taskId = newTaskId))
                }
                backup.checklist.groupBy { it.taskId }.forEach { (originalId, items) ->
                    val newTaskId = idMap[originalId] ?: return@forEach
                    checklistDao.replaceForTask(newTaskId, items)
                }
            }
        } catch (e: Exception) {
            extraction.created.forEach { it.delete() }   // rollback des photos nouvellement créées
            throw e
        }

        // ── Base remplacée avec succès : le reste ne peut plus faire échouer l'import ──
        oldTasks.forEach {
            NotificationScheduler.cancelForTask(ctx, it)
            NotificationHelper.dismiss(ctx, it.id)   // elle annonçait une tâche qui n'existe plus
        }
        val keptPhotos = inserted.mapNotNull { it.attachmentFileName }.toSet()
        oldTasks.mapNotNull { it.attachmentFileName }
            .filter { it !in keptPhotos }
            .forEach { AttachmentStorage.delete(ctx, it) }

        // Réglages restaurés AVANT la reprogrammation, pour que les notifs utilisent l'heure/avance importées.
        val restoredTheme = backup.settings?.let { s ->
            s.trashDays?.let { TrashRetention.set(ctx, it) }
            NotificationPreference.save(ctx, s.notifyHour, s.notifyAdvance)
            AlarmSettings.preferences(ctx).edit {
                s.alarmSound?.let { putString(AlarmSettings.SOUND, it) }
                s.alarmVibrate?.let { putBoolean(AlarmSettings.VIBRATE, it) }
                s.alarmMinutes?.let { putInt(AlarmSettings.MINUTES, it) }
                s.alarmSnooze?.let { putInt(AlarmSettings.SNOOZE_MINUTES, it) }
            }
            AppPreference.setRetentionDays(ctx, s.retentionDays)
            // null = export antérieur à ce champ : on ne touche pas au compteur du téléphone.
            s.completedCount?.let { AppPreference.setCompletedCount(ctx, it) }
            s.completedSince?.let { AppPreference.setCompletedSince(ctx, it) }
            AppTheme.fromStored(s.theme).also { ThemePreference.set(ctx, it) }
        }
        inserted.forEach { NotificationScheduler.scheduleForTask(ctx, it) }
        doUpdateWidget()
        return restoredTheme
    }

    fun undoMarkDone(task: Task, previousLastDoneAt: Long, checkedItemIds: List<Int> = emptyList()) {
        viewModelScope.launch {
            actions.undoMarkDone(task.id, previousLastDoneAt, task.snoozedUntil, checkedItemIds)
            doUpdateWidget()
        }
    }

    fun historyBetween(start: Long, end: Long): Flow<List<TaskHistory>> = historyDao.historyBetween(start, end)

    /** Redessine le widget sans rien changer en base (ex. après un changement de thème). */
    fun refreshWidget() {
        viewModelScope.launch { doUpdateWidget() }
    }

    private suspend fun doUpdateWidget() {
        try {
            PulseTaskWidget().updateAll(getApplication<Application>())
        } catch (e: Exception) {
            android.util.Log.e("PulseTask", "Widget update failed", e)
        }
    }
}

