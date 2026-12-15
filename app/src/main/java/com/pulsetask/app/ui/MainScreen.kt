// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui
import androidx.core.content.edit
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.pulsetask.app.ui.theme.PulseTaskLayout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsetask.app.R
import com.pulsetask.app.data.AppPreference
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.sortedForTaskList
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.data.daysRemainingAt
import com.pulsetask.app.data.effectiveDueAt
import com.pulsetask.app.data.isOneShotDone
import com.pulsetask.app.viewmodel.TaskViewModel
import kotlinx.coroutines.delay

private fun hasNotifPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun openAppNotificationSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: TaskViewModel = viewModel(),
    onOpenArchive: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenCalendar: () -> Unit = {},
    onAddTask: () -> Unit = {},
    onEditTask: (Int) -> Unit = {},
    onOpenTaskAction: (Int) -> Unit = {},
    scrollToSomeday: Boolean = false,
    onScrolledToSomeday: () -> Unit = {}
) {
    val justAddedTaskId by viewModel.justAddedTaskId.collectAsStateWithLifecycle()
    val undoItems by viewModel.undoItems.collectAsStateWithLifecycle()
    val deleteUndoItems by viewModel.deleteUndoItems.collectAsStateWithLifecycle()
    val skipUndoItems by viewModel.skipUndoItems.collectAsStateWithLifecycle()
    val justEditedTask by viewModel.justEditedTask.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val todayFilter by viewModel.todayFilter.collectAsStateWithLifecycle()
    val sourceTasks by viewModel.tasks.collectAsStateWithLifecycle()
    val checklistLabels by viewModel.checklistLabels.collectAsStateWithLifecycle()
    val doneTodayIds by viewModel.doneTodayIds.collectAsStateWithLifecycle()
    val currentDay by viewModel.currentDay.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Disparition progressive : le temps de son fondu, une carte garde sa place et son contenu.
    val leavingTasks by viewModel.leavingTasks.collectAsStateWithLifecycle()
    val tasks = remember(sourceTasks, leavingTasks) {
        if (leavingTasks.isEmpty()) sourceTasks
        else sourceTasks?.map { leavingTasks[it.id]?.before ?: it }
            ?.sortedForTaskList(viewModel.leavingOrder)
    }
    val cardFadesScope = rememberCoroutineScope()
    val cardFades = remember { CardFades(cardFadesScope, viewModel::finishLeaving) }
    LaunchedEffect(leavingTasks.keys) { cardFades.sync(leavingTasks.keys) }
    // Tap sur une carte : la page d'actions, comme depuis la notification ou le widget (avant :
    // seulement pour une tâche avec liste, le formulaire sinon). Tâche en pause ou terminée : le
    // formulaire (rien à y « faire »). Le picto de catégorie, lui, ouvre toujours le formulaire.
    val openTask: (Task) -> Unit = { t ->
        if (!t.isDisabled && !t.isOneShotDone) onOpenTaskAction(t.id) else onEditTask(t.id)
    }
    val editFromIcon: (Task) -> Unit = { t ->
        AppPreference.countEditShortcutUse(context)
        onEditTask(t.id)
    }
    // Rappel de sauvegarde : évalué à l'ouverture de l'écran (60 j sans export, hors masquage)
    var showBackupBanner by remember { mutableStateOf(AppPreference.shouldShowBackupReminder(context)) }
    val listState = rememberLazyListState()
    // Après création / modification : carte à rejoindre (la liste peut d'abord devoir retirer un
    // filtre ou une recherche qui la masque), carte mise en évidence, message de création.
    var pendingRevealId   by remember { mutableStateOf<Int?>(null) }
    var highlightedTaskId by remember { mutableStateOf<Int?>(null) }
    var highlightRun      by remember { mutableIntStateOf(0) }
    var addedMessage      by remember { mutableStateOf<String?>(null) }
    val locale = java.util.Locale.ENGLISH
    val resources = LocalResources.current
    LaunchedEffect(highlightRun) {
        if (highlightRun > 0) { delay(2_500); highlightedTaskId = null }
    }
    LaunchedEffect(addedMessage) {
        if (addedMessage != null) { delay(3_500); addedMessage = null }
    }

    // Barre de filtre par catégorie : règles dans CategoryFilterRules (seuils, ordre du picker).
    val usedCategories = remember(tasks) {
        CategoryFilterRules.usedCategories(tasks.orEmpty(), taskIconOptions.map { it.key })
    }
    val showCategoryFilter = remember(tasks) { CategoryFilterRules.shouldShow(tasks.orEmpty()) }

    // « Aujourd'hui » : en retard + du jour (même règle que la tuile). La puce apparaît dès la
    // première tâche concernée (pas de seuil, contrairement aux catégories), et reste affichée
    // tant qu'elle est sélectionnée, même à 0 (elle ne disparaît pas sous le doigt).
    val nowMillis = System.currentTimeMillis()
    val dueTodayCount = remember(tasks, currentDay) {
        tasks.orEmpty().count { TaskRules.isDueToday(it, currentDay) }
    }
    val showTodayChip = dueTodayCount > 0 || todayFilter
    val progress = remember(sourceTasks, doneTodayIds, currentDay) {
        dailyProgress(sourceTasks.orEmpty(), doneTodayIds, currentDay)
    }

    // Repli de sécurité : si on repasse sous le seuil ou que la catégorie active
    // disparaît, on revient à « Toutes » (pas de filtre fantôme caché).
    LaunchedEffect(usedCategories) {
        val sel = selectedCategory
        if (sel != null && (!showCategoryFilter || sel !in usedCategories)) {
            viewModel.setCategoryFilter(null)
        }
    }

    // Sauvegardés (rotation…) : la recherche en cours et le dialogue « Reporter » ouvert, retrouvé
    // par l'id de sa tâche (une Task entière ne se met pas dans le Bundle).
    var reminderId by rememberSaveable { mutableStateOf<Int?>(null) }
    var snoozingTaskId    by rememberSaveable { mutableStateOf<Int?>(null) }
    val snoozingTask      = snoozingTaskId?.let { id -> tasks.orEmpty().find { it.id == id } }
    var scrollTopOnUpdate by remember { mutableStateOf(false) }
    var searchActive      by rememberSaveable { mutableStateOf(false) }
    // « Scanner un QR code » (menu ⋮) : panneau du bas ; lanceurs au niveau de l'écran (cf. rememberQrScanner).
    var showScanSheet     by rememberSaveable { mutableStateOf(false) }
    val qrScanner = rememberQrScanner(viewModel)
    if (showScanSheet) ScanQrSheet(scanner = qrScanner, onDismiss = { showScanSheet = false })
    var searchQuery       by rememberSaveable { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Efface/ferme la recherche ; le retour en haut se fait dans le LaunchedEffect ci-dessous,
    // une fois la liste complète (non filtrée) effectivement recomposée.
    val clearSearch: () -> Unit = { searchQuery = "" }
    // searchQuery vaut "" dès la composition initiale (valeur de départ) : sans le garde-fou
    // isFirstSearchEffect, ce effect scrollait en haut à CHAQUE lancement de l'appli, en course
    // avec n'importe quel autre scroll programmatique voulu au démarrage (ex. l'ancre "Un jour"
    // depuis la notif digest, qui perdait systématiquement cette course).
    var isFirstSearchEffect by remember { mutableStateOf(true) }
    LaunchedEffect(searchQuery) {
        if (isFirstSearchEffect) { isFirstSearchEffect = false }
        // (pas pendant qu'on rejoint une carte : c'est ce défilement-là qui doit gagner)
        else if (searchQuery.isEmpty() && pendingRevealId == null) listState.scrollToItem(0)
    }

    BackHandler(enabled = searchActive) { searchActive = false; clearSearch() }
    LaunchedEffect(searchActive) {
        if (searchActive) { searchFocusRequester.requestFocus(); keyboard?.show() }
    }

    // Reste en haut de liste après une complétion faite depuis le haut
    LaunchedEffect(tasks) {
        if (scrollTopOnUpdate) { listState.scrollToItem(0); scrollTopOnUpdate = false }
    }

    // Une carte qui change de place reste suivie par la liste (ancrage par clé de la LazyColumn) :
    // depuis le haut de liste, on y revient au lieu de suivre la carte vers le bas.
    val keepTopIfAtTop: () -> Unit = {
        if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
            scrollTopOnUpdate = true
        }
    }
    val markDoneWithUndo: (Task) -> Unit = { task ->
        keepTopIfAtTop()
        viewModel.markDoneWithUndo(task)
    }

    // ── Permission notifications ─────────────────────────────────────────────
    val prefs = remember { context.getSharedPreferences("maintask_prefs", Context.MODE_PRIVATE) }
    var notifGranted by remember { mutableStateOf(hasNotifPermission(context)) }
    var swipeEnabled by remember { mutableStateOf(AppPreference.isSwipeEnabled(context)) }
    // Rafraîchit l'état au retour des réglages système / de l'écran Réglages
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = hasNotifPermission(context)
                swipeEnabled = AppPreference.isSwipeEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Demande depuis le bouton + : enchaîne sur l'ouverture du formulaire
    val addPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted; onAddTask() }

    // Demande depuis le bandeau : met juste à jour l'état
    val bannerPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    val onBannerClick: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("notif_requested", false)) {
            prefs.edit { putBoolean("notif_requested", true) }
            bannerPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Déjà demandé une fois : seul un passage par les réglages peut réactiver
            openAppNotificationSettings(context)
        }
    }

    Scaffold(
        topBar = {
            MainTopBar(
                searchActive         = searchActive,
                searchQuery          = searchQuery,
                onSearchQueryChange  = { searchQuery = it },
                searchFocusRequester = searchFocusRequester,
                onOpenSearch         = { searchActive = true },
                onCloseSearch        = { searchActive = false; clearSearch() },
                onClearSearch        = clearSearch,
                onOpenCalendar       = onOpenCalendar,
                onOpenArchive = onOpenArchive,
                onOpenSettings       = onOpenSettings,
                onScanQr             = { showScanSheet = true },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && !notifGranted && !prefs.getBoolean("notif_requested", false)) {
                        prefs.edit { putBoolean("notif_requested", true) }
                        addPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onAddTask()
                    }
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.fab_new_task)) },
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp)
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
          Column(modifier = Modifier.widthIn(max = PulseTaskLayout.contentWidth).fillMaxSize()) {
            if (!notifGranted && tasks?.isNotEmpty() == true) {
                NotifPermissionBanner(onClick = onBannerClick)
            }
            if (showBackupBanner && tasks?.isNotEmpty() == true) {
                BackupReminderBanner(
                    onClick   = onOpenSettings,
                    onDismiss = {
                        AppPreference.snoozeBackupBanner(context)
                        showBackupBanner = false
                    }
                )
            }
            if (!searchActive && sourceTasks != null) {
                DashboardSummary(currentDay, progress) { viewModel.setTodayFilter(true) }
            }
            if (showCategoryFilter || showTodayChip) {
                CategoryFilterRow(
                    usedCategories = if (showCategoryFilter) usedCategories else emptyList(),
                    selected       = selectedCategory,
                    onSelect       = { viewModel.setCategoryFilter(it) },
                    todayCount     = if (showTodayChip) dueTodayCount else null,
                    todaySelected  = todayFilter,
                    onSelectToday  = { viewModel.setTodayFilter(true) }
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                tasks == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                tasks.isEmpty() -> EmptyTaskList()
                else -> {
                    // Filtres, recherche et sections : règles pures dans TaskListSections (testées).
                    val sections = remember(tasks, todayFilter, selectedCategory, searchQuery, currentDay, checklistLabels) {
                        TaskListSections.of(tasks, todayFilter, selectedCategory, searchQuery, currentDay, checklistLabels)
                    }
                    val allTasks      = sections.all
                    val activeTasks   = sections.active
                    val aFaireUnJour  = sections.someday
                    val disabledTasks = sections.paused
                    val doneOneShot   = sections.done

                    // Tâche tout juste créée : on attend qu'elle soit réellement dans `tasks` (Flow Room,
                    // asynchrone — cf. 3.26.1) avant d'aller la montrer, avec un message « Tâche
                    // ajoutée · date ». Avant (jusqu'à 4.0.x), la liste remontait juste en haut : une
                    // tâche due dans 30 jours, au milieu d'une longue liste, restait hors de l'écran.
                    LaunchedEffect(justAddedTaskId, tasks) {
                        val id = justAddedTaskId ?: return@LaunchedEffect
                        val added = tasks.orEmpty().find { it.id == id } ?: return@LaunchedEffect
                        val due = if (added.recurrenceType == "ONE_SHOT" && added.targetDate == 0L)
                            resources.getString(R.string.form_oneshot_someday)
                        else formatShortDay(added.effectiveDueAt, locale)
                        addedMessage = resources.getString(R.string.task_added_label, due)
                        pendingRevealId = id
                        viewModel.consumeJustAddedTask()
                    }
                    // Tâche modifiée : même chose sans message, une fois la version ENREGISTRÉE présente
                    // dans `tasks` (sinon on rejoindrait son ancienne place dans la liste).
                    LaunchedEffect(justEditedTask, tasks) {
                        val edited = justEditedTask ?: return@LaunchedEffect
                        if (tasks.orEmpty().none { it == edited }) return@LaunchedEffect
                        pendingRevealId = edited.id
                        viewModel.consumeJustEditedTask()
                    }
                    LaunchedEffect(pendingRevealId, allTasks) {
                        val id = pendingRevealId ?: return@LaunchedEffect
                        val target = tasks.orEmpty().find { it.id == id }
                        if (target == null) { pendingRevealId = null; return@LaunchedEffect }
                        // Un filtre ou une recherche la masque : on les retire, la liste se recompose
                        // et cet effet repart avec les nouvelles sections.
                        if (selectedCategory != null && target.iconKey != selectedCategory) {
                            viewModel.setCategoryFilter(null); return@LaunchedEffect
                        }
                        if (todayFilter && !TaskRules.isDueToday(target, System.currentTimeMillis())) {
                            viewModel.setTodayFilter(false); return@LaunchedEffect
                        }
                        if (!TaskListSections.matchesSearch(target, searchQuery, checklistLabels)) {
                            searchQuery = ""; searchActive = false; return@LaunchedEffect
                        }
                        val index = sections.indexOf(id)
                        if (index != null) {
                            val info = listState.layoutInfo
                            val shown = info.visibleItemsInfo.firstOrNull { it.key == id }
                            val fullyVisible = shown != null && shown.offset >= info.viewportStartOffset &&
                                shown.offset + shown.size <= info.viewportEndOffset
                            // Une carte au-dessus pour garder le contexte (sauf tout en haut).
                            if (!fullyVisible) listState.animateScrollToItem((index - 1).coerceAtLeast(0))
                            highlightedTaskId = id
                            highlightRun++
                        }
                        pendingRevealId = null
                    }

                    // Ancre vers "Un jour" depuis la notif digest mensuelle. Index calculable
                    // directement : la section suit toujours activeTasks sans rien entre les
                    // deux. Pas de garantie qu'elle arrive collée en haut de l'écran : si elle
                    // est proche de la fin de la liste, LazyColumn refuse de laisser du vide en
                    // bas et se cale au plus loin possible — elle reste visible, juste pas
                    // toujours en haut (accepté : pas assez de contenu dessous pour faire mieux).
                    LaunchedEffect(scrollToSomeday) {
                        if (scrollToSomeday) {
                            if (aFaireUnJour.isNotEmpty()) {
                                listState.scrollToItem(activeTasks.size)
                            }
                            onScrolledToSomeday()
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // Bas généreux : sans ça, le dernier élément (ex. bouton restaurer
                        // de la dernière tâche « Terminée ») reste caché sous le bouton +.
                        contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (allTasks.isEmpty() && todayFilter && searchQuery.isBlank()) {
                            // Filtre « Aujourd'hui » vidé : tout est fait (le bouton + reste là)
                            item {
                                val next = tasks.orEmpty()
                                    .filter { !it.isDisabled && !it.isOneShotDone &&
                                        !(it.recurrenceType == "ONE_SHOT" && it.targetDate == 0L) }
                                    .minByOrNull { it.effectiveDueAt }
                                TodayAllDone(
                                    nextTask  = next?.let { t ->
                                        val day = if (t.daysRemainingAt(nowMillis) == 1)
                                            stringResource(R.string.today_next_tomorrow)
                                        else formatShortDay(t.effectiveDueAt, locale, nowMillis)
                                        stringResource(R.string.today_next_task, t.title, day)
                                    },
                                    onShowAll = { viewModel.setTodayFilter(false) },
                                )
                            }
                        } else if (allTasks.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text  = stringResource(R.string.search_no_results),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        items(activeTasks, key = { it.id }) { task ->
                          MovingListItem {
                            if (swipeEnabled) {
                                SwipeableTaskCard(
                                    task           = task,
                                    hasChecklist = task.id in checklistLabels,
                                    onMarkDone     = { markDoneWithUndo(task) },
                                    onEdit         = { openTask(task) },
                                    onEditIcon     = { editFromIcon(task) },
                                    onReminder = { reminderId = task.id },
                                    onSnoozeDialog = { snoozingTaskId = task.id },
                                    doneToday      = task.id in doneTodayIds,
                                    highlighted    = task.id == highlightedTaskId,
                                    fade = { cardFades.alpha(task.id) },
                                    leavingDone = leavingTasks[task.id]?.done == true
                                )
                            } else {
                                TaskCard(
                                    task       = task,
                                    hasChecklist = task.id in checklistLabels,
                                    onMarkDone = { markDoneWithUndo(task) },
                                    onEdit     = { openTask(task) },
                                    onEditIcon = { editFromIcon(task) },
                                    onReminder = { reminderId = task.id },
                                    doneToday  = task.id in doneTodayIds,
                                    highlighted = task.id == highlightedTaskId,
                                    fade = { cardFades.alpha(task.id) },
                                    leavingDone = leavingTasks[task.id]?.done == true
                                )
                            }
                          }
                        }

                        if (aFaireUnJour.isNotEmpty()) {
                            item(key = "section_someday") { MovingListItem { SectionHeader(stringResource(R.string.section_someday)) } }
                            items(aFaireUnJour, key = { it.id }) { task ->
                              MovingListItem {
                                if (swipeEnabled) {
                                    SwipeableTaskCard(
                                        task           = task,
                                        hasChecklist = task.id in checklistLabels,
                                        onMarkDone     = { markDoneWithUndo(task) },
                                        onEdit         = { openTask(task) },
                                        onEditIcon     = { editFromIcon(task) },
                                        onSnoozeDialog = null,
                                        highlighted    = task.id == highlightedTaskId,
                                        fade = { cardFades.alpha(task.id) },
                                        leavingDone = leavingTasks[task.id]?.done == true
                                    )
                                } else {
                                    TaskCard(
                                        task       = task,
                                        hasChecklist = task.id in checklistLabels,
                                        onMarkDone = { markDoneWithUndo(task) },
                                        onEdit     = { openTask(task) },
                                        onEditIcon = { editFromIcon(task) },
                                        highlighted = task.id == highlightedTaskId,
                                        fade = { cardFades.alpha(task.id) },
                                        leavingDone = leavingTasks[task.id]?.done == true
                                    )
                                }
                              }
                            }
                        }

                        if (disabledTasks.isNotEmpty()) {
                            item(key = "section_paused") { MovingListItem { SectionHeader(stringResource(R.string.section_paused)) } }
                            items(disabledTasks, key = { it.id }) { task ->
                              MovingListItem {
                                TaskCard(task = task,
                                    hasChecklist = task.id in checklistLabels,
                                    onMarkDone = { markDoneWithUndo(task) },
                                    onEdit     = { onEditTask(task.id) },
                                    onEditIcon = { editFromIcon(task) },
                                    highlighted = task.id == highlightedTaskId)
                              }
                            }
                        }

                        if (doneOneShot.isNotEmpty()) {
                            item(key = "section_done") { MovingListItem { SectionHeader(stringResource(R.string.section_done)) } }
                            items(doneOneShot, key = { it.id }) { task ->
                              MovingListItem {
                                TaskCard(task = task,
                                    hasChecklist = task.id in checklistLabels,
                                    onMarkDone = {},
                                    onEdit     = { onEditTask(task.id) },
                                    onEditIcon = { editFromIcon(task) },
                                    onRestore  = { viewModel.undoMarkDone(task, 0L) },
                                    highlighted = task.id == highlightedTaskId)
                              }
                            }
                        }
                    }
                }
            }
            }
          }

            if (undoItems.isNotEmpty() || deleteUndoItems.isNotEmpty() || skipUndoItems.isNotEmpty() || addedMessage != null) {
                UndoSnackbarStack(
                    items          = undoItems,
                    onUndo         = { item -> keepTopIfAtTop(); viewModel.performUndo(item) },
                    onExpire       = { item -> viewModel.dismissUndo(item) },
                    deleteItems    = deleteUndoItems,
                    onUndoDelete   = { item -> keepTopIfAtTop(); viewModel.performDeleteUndo(item) },
                    onExpireDelete = { item -> viewModel.dismissDeleteUndo(item) },
                    skipItems      = skipUndoItems,
                    onUndoSkip     = { item -> keepTopIfAtTop(); viewModel.performSkipUndo(item) },
                    onExpireSkip   = { item -> viewModel.dismissSkipUndo(item) },
                    infoMessage    = addedMessage,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 88.dp)
                )
            }
        }
    }

    tasks.orEmpty().find { it.id == reminderId }?.let { task ->
        QuickReminder(task, { reminderId = null },
            rememberSkipChoice(task) { keepTopIfAtTop(); viewModel.skipWithUndo(task); reminderId = null },
            { millis -> keepTopIfAtTop(); viewModel.snoozeUntil(task, millis); reminderId = null },
            viewModel::updateReminder)
    }

    snoozingTask?.takeIf { TaskRules.canSnooze(it) }?.let { task ->
        SnoozeSheet(
            task = task,
            skip          = rememberSkipChoice(task) { keepTopIfAtTop(); viewModel.skipWithUndo(task); snoozingTaskId = null },
            onSnoozeUntil = { millis -> keepTopIfAtTop(); viewModel.snoozeUntil(task, millis); snoozingTaskId = null },
            onDismiss     = { snoozingTaskId = null }
        )
    }
}

