// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsetask.app.R
import com.pulsetask.app.ui.theme.PulseTaskLayout
import com.pulsetask.app.data.AttachmentStorage
import com.pulsetask.app.data.ChecklistItem
import com.pulsetask.app.data.DateLogic
import com.pulsetask.app.data.DraftItem
import com.pulsetask.app.data.FrequentIcons
import com.pulsetask.app.data.SharedText
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskDraft
import com.pulsetask.app.data.TaskRules
import com.pulsetask.app.notification.NotificationPreference
import com.pulsetask.app.viewmodel.TaskViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun formatDate(millis: Long): String =
    SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.ENGLISH,"d MMMM yyyy"), Locale.ENGLISH).format(Date(millis))

@Composable
fun TaskFormScreen(
    viewModel: TaskViewModel = viewModel(),
    taskId: Int? = null,
    // Création depuis la liste filtrée sur une catégorie : cette catégorie est présélectionnée.
    presetIconKey: String? = null,
    // Tâche reçue d'un partage : le formulaire de création s'ouvre rempli.
    draft: TaskDraft? = null,
    onBack: () -> Unit = {}
) {
    // Modifiable en interne (pas juste dérivé du paramètre) : après une duplication,
    // on bascule sur le nouvel id sans changer d'écran ni de destination de navigation.
    // Sauvegardé : après une rotation, on reste sur la copie (et pas sur la tâche d'origine).
    var currentTaskId by rememberSaveable(taskId) { mutableStateOf(taskId) }
    var loadedTask by remember { mutableStateOf<Task?>(null) }
    var loadedChecklist by remember { mutableStateOf<List<ChecklistItem>>(emptyList()) }
    var loading    by remember { mutableStateOf(currentTaskId != null) }

    LaunchedEffect(currentTaskId) {
        val id = currentTaskId
        if (id != null) {
            loading = true
            loadedTask = viewModel.getTaskById(id)
            loadedChecklist = viewModel.getChecklist(id)
            loading = false
        } else {
            loadedTask = null
            loadedChecklist = emptyList()
        }
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    // key() force un état de formulaire tout neuf quand on bascule sur la copie
    // (sinon les champs remember garderaient les valeurs de la tâche d'origine).
    key(loadedTask?.id) {
        TaskFormContent(
            viewModel    = viewModel,
            task         = loadedTask,
            initialChecklist = loadedChecklist,
            presetIconKey = presetIconKey,
            draft        = draft,
            onBack       = onBack,
            onDuplicated = { newId -> currentTaskId = newId }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TaskFormContent(
    viewModel: TaskViewModel,
    task: Task?,
    initialChecklist: List<ChecklistItem>,
    presetIconKey: String?,
    draft: TaskDraft?,
    onBack: () -> Unit,
    onDuplicated: (Int) -> Unit = {}
) {
    val context      = LocalContext.current
    // Textes lus via LocalResources (suivent un changement de configuration, contrairement à context)
    val resources    = LocalResources.current
    val focusManager = LocalFocusManager.current
    val keyboard     = LocalSoftwareKeyboardController.current
    val scrollState  = rememberScrollState()
    val titleFocusRequester = remember { FocusRequester() }
    // Curseur direct dans « Intitulé » à la création seulement (pas à l'édition, pour ne pas
    // rouvrir le clavier sur une tâche qu'on ouvre juste pour la consulter). Une seule fois : pas à
    // nouveau après une rotation (le clavier se rouvrait sur l'intitulé, quel que soit le champ en cours).
    var titleAutoFocused by rememberSaveable { mutableStateOf(false) }
    // Rempli par un partage : bandeau « Tâche reçue », et confirmation avant de ressortir (le
    // contenu reçu serait perdu sans prévenir). Sauvegardé : le brouillon n'est lu qu'une fois.
    val fromShare = rememberSaveable { draft != null }

    // Ferme le clavier AVANT de naviguer : évite la bagarre entre le callback de
    // retour de l'IME (prioritaire avec le retour prédictif) et la navigation.
    val dismissAndBack: () -> Unit = { focusManager.clearFocus(); keyboard?.hide(); onBack() }

    val weekDayOptions = remember(resources) {
        listOf(
            resources.getString(R.string.day_mon) to Calendar.MONDAY,
            resources.getString(R.string.day_tue) to Calendar.TUESDAY,
            resources.getString(R.string.day_wed) to Calendar.WEDNESDAY,
            resources.getString(R.string.day_thu) to Calendar.THURSDAY,
            resources.getString(R.string.day_fri) to Calendar.FRIDAY,
            resources.getString(R.string.day_sat) to Calendar.SATURDAY,
            resources.getString(R.string.day_sun) to Calendar.SUNDAY
        )
    }

    val tomorrowMillis = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todayMillis = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    // Tout ce que l'utilisateur saisit est en rememberSaveable : une rotation, un passage en mode
    // sombre ou le retour de l'appareil photo après que le système a détruit l'activité ne vident
    // plus le formulaire (avant : tout était en remember, perdu à chaque recréation de l'activité).
    var title          by rememberSaveable { mutableStateOf(task?.title ?: draft?.title ?: "") }
    // Curseur dans « Intitulé » à la création, sauf s'il est déjà rempli (tâche reçue).
    LaunchedEffect(Unit) {
        if (task == null && !titleAutoFocused) {
            titleAutoFocused = true
            if (title.isBlank()) titleFocusRequester.requestFocus()
        }
    }
    var intervalText   by rememberSaveable { mutableStateOf(
        when {
            task != null -> if (task.recurrenceType == "DAYS") task.intervalDays.toString() else ""
            draft?.recurrenceType == "DAYS" -> draft.intervalDays.toString()
            else -> ""
        }
    ) }
    // Catégorie de départ : celle de la tâche, ou en création celle du filtre actif de la liste.
    // C'est un choix de l'appli, pas de l'utilisateur : ressortir sans rien toucher ne demande pas
    // « Quitter sans enregistrer ? » (hasChanges compare à cette valeur).
    // Sans choix (pas de filtre de catégorie, pas de brouillon) : « Autre », pour que le titre suffise.
    val initialIcon = rememberSaveable {
        task?.iconKey?.takeIf { it.isNotBlank() } ?: listOfNotNull(draft?.iconKey, presetIconKey)
            .firstOrNull { key -> taskIconOptions.any { it.key == key } } ?: FrequentIcons.DEFAULT_KEY
    }
    var selectedIcon   by rememberSaveable { mutableStateOf(initialIcon) }
    var noteField by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(task?.note ?: draft?.note ?: ""))
    }
    val note = noteField.text

    // ── Pièce jointe (photo) ──────────────────────────────────────────────
    // originalAttachmentFileName ne bouge jamais : sert à savoir, à la sauvegarde ou à
    // l'abandon, quel fichier était déjà là avant cette session d'édition (pour ne
    // supprimer que ce qu'il faut, jamais un fichier encore référencé ailleurs).
    val originalAttachmentFileName = remember { task?.attachmentFileName }
    var attachmentFileName by rememberSaveable { mutableStateOf(task?.attachmentFileName ?: draft?.attachmentFileName) }
    // Fichier où l'appareil photo écrit : sauvegardé (son chemin), car l'activité peut être détruite
    // pendant que l'appareil photo est au premier plan — sinon la photo prise était perdue.
    var pendingCameraFile  by rememberSaveable(stateSaver = FileSaver) { mutableStateOf<java.io.File?>(null) }

    // Copie et compression d'une photo (cf. PhotoSizing) hors du thread principal : décoder une
    // photo de 12 Mpx ou plus prend un moment. Indicateur à la place des boutons en attendant.
    val photoScope = rememberCoroutineScope()
    var processingPhoto by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processingPhoto = true
            photoScope.launch {
                withContext(Dispatchers.IO) { AttachmentStorage.copyFromUri(context, uri) }
                    ?.let { attachmentFileName = it }
                processingPhoto = false
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null && file.exists() && file.length() > 0L) {
            processingPhoto = true
            photoScope.launch {
                withContext(Dispatchers.IO) { AttachmentStorage.compressInPlace(file) }
                attachmentFileName = file.name
                processingPhoto = false
            }
        } else {
            file?.delete()
        }
    }
    val launchCamera: () -> Unit = {
        val file = AttachmentStorage.newCameraTargetFile(context)
        pendingCameraFile = file
        if (!cameraLauncher.launchOrToast(context, AttachmentStorage.uriFor(context, file))) {
            // Aucune appli photo (désactivée…) : rien ne sera écrit dans ce fichier.
            pendingCameraFile = null
            file.delete()
        }
    }
    // Appareil sans aucune caméra (certaines tablettes, Chromebook) : pas de bouton « Prendre une
    // photo », la galerie prend toute la largeur. La caméra est déclarée facultative dans le
    // manifeste, sinon l'appli ne s'installerait même pas sur ces appareils.
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) launchCamera() }
    val onTakePhoto: () -> Unit = {
        focusManager.clearFocus()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // ── Checklist ─────────────────────────────────────────────────────────
    // Une tâche est « une liste » dès qu'elle a au moins un article (pas de type dédié).
    // Le formulaire compose la liste ; on coche depuis la page d'actions (TaskActionScreen).
    var checklist    by rememberSaveable(stateSaver = ChecklistSaver) {
        mutableStateOf(
            draft?.items?.mapIndexed { i, it -> FormChecklistItem(i, it.label, it.checked) }
                ?: initialChecklist.mapIndexed { i, it -> FormChecklistItem(i, it.label, it.isChecked) }
        )
    }
    var nextItemKey  by rememberSaveable { mutableIntStateOf(checklist.size) }
    var focusItemKey by remember { mutableStateOf<Int?>(null) }
    // Articles réellement enregistrés : trimés, lignes vides ignorées.
    val cleanedChecklist = checklist.map { it.copy(label = it.label.trim()) }.filter { it.label.isNotEmpty() }
    val checklistChanged = cleanedChecklist.map { it.label to it.isChecked } !=
        initialChecklist.map { it.label to it.isChecked }

    // Tâche reçue par QR code : tout est repris (un partage en texte n'a pas de récurrence).
    val transfer = draft?.takeIf { it.recurrenceType != null }
    var recurrenceType by rememberSaveable { mutableStateOf(task?.recurrenceType ?: transfer?.recurrenceType ?: "ONE_SHOT") }
    var weekDays       by rememberSaveable { mutableIntStateOf(task?.weekDays ?: transfer?.weekDays ?: 0) }
    var monthDays      by rememberSaveable { mutableIntStateOf(task?.monthDays ?: transfer?.monthDays ?: 0) }
    var isDisabled     by rememberSaveable { mutableStateOf(task?.isDisabled ?: false) }
    // Par défaut (nouvelle tâche) : « Demain », pour éviter d'ouvrir le calendrier à la création.
    var oneShotHasDate by rememberSaveable { mutableStateOf(
        task?.targetDate?.let { it > 0L } ?: transfer?.let { it.recurrenceType == "ONE_SHOT" && it.dueAt > 0L } ?: true
    ) }
    // Ponctuelle reportée : le champ montre le jour du REPORT, comme la liste (TaskRules.formDueDate).
    val initialTargetDate = remember {
        task?.let { TaskRules.formDueDate(it) }
            ?: transfer?.let { if (it.recurrenceType == "ONE_SHOT") it.dueAt else 0L }
            ?: tomorrowMillis
    }
    // Récurrente reçue : sa prochaine échéance est celle de l'expéditeur, tant que la règle reçue
    // n'est pas modifiée ici (sinon, comme toute nouvelle tâche, elle part d'aujourd'hui).
    val receivedFirstDue = rememberSaveable {
        transfer?.takeIf { it.recurrenceType != "ONE_SHOT" }?.dueAt ?: 0L
    }
    val receivedRule = rememberSaveable {
        transfer?.let { recurrenceRuleKey(it.recurrenceType!!, it.intervalDays.toString(), it.weekDays, it.monthDays) } ?: ""
    }
    val photoExpected  = rememberSaveable { draft?.photoExpected == true }
    val senderOutdated = rememberSaveable { draft?.senderOutdated == true }
    var targetDate     by rememberSaveable { mutableLongStateOf(initialTargetDate) }
    var recurrenceStartDay by rememberSaveable { mutableStateOf(task?.recurrenceStartDay ?: transfer?.recurrenceStartDay) }
    var showStartPicker by rememberSaveable { mutableStateOf(false) }
    val startDayToSave = recurrenceStartDay.takeUnless { recurrenceType == "ONE_SHOT" }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showHistory    by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    val initialOptions = remember { task?.options ?: transfer?.options ?: com.pulsetask.app.data.TaskOptions() }
    var options by rememberSaveable { mutableStateOf(initialOptions) }
    val initialHour = remember { task?.notifyHour ?: transfer?.notifyHour ?: 11 }
    val initialAdvance = remember { task?.notifyAdvance ?: transfer?.notifyAdvance ?: "J0" }
    var notifHour by rememberSaveable { mutableIntStateOf(initialHour) }
    var notifAdvance by rememberSaveable { mutableStateOf(initialAdvance) }
    val firstDueApplies = receivedFirstDue > 0L &&
        recurrenceRuleKey(recurrenceType, intervalText, weekDays, monthDays) == receivedRule

    // Le formulaire a-t-il été modifié par rapport à son état initial ?
    val hasChanges = options != initialOptions || fromShare || attachmentFileName != originalAttachmentFileName || checklistChanged || if (task == null) {
        title.isNotBlank() || intervalText.isNotBlank() || selectedIcon != initialIcon ||
            note.isNotBlank() || recurrenceType != "ONE_SHOT" || weekDays != 0 || monthDays != 0 ||
            isDisabled || !oneShotHasDate || targetDate != tomorrowMillis ||
            notifHour != initialHour || notifAdvance != initialAdvance
    } else {
        // initialIcon, pas task.iconKey : une tâche sans icône (ancienne sauvegarde) s'ouvre sur « Autre »
        // et ne doit pas demander « Quitter sans enregistrer ? » si l'on n'a rien touché.
        title != task.title || selectedIcon != initialIcon || note != task.note ||
            recurrenceType != task.recurrenceType || startDayToSave != task.recurrenceStartDay || weekDays != task.weekDays ||
            monthDays != task.monthDays || isDisabled != task.isDisabled ||
            oneShotHasDate != (task.targetDate > 0L) || targetDate != initialTargetDate ||
            notifHour != task.notifyHour || notifAdvance != task.notifyAdvance ||
            (recurrenceType == "DAYS" && intervalText != task.intervalDays.toString())
    }

    // Pièce jointe ajoutée/remplacée pendant cette session mais jamais sauvegardée : elle
    // n'est référencée nulle part ailleurs, on peut la supprimer sans risque à l'abandon.
    val discardUnsavedAttachment: () -> Unit = {
        if (attachmentFileName != null && attachmentFileName != originalAttachmentFileName) {
            AttachmentStorage.delete(context, attachmentFileName)
        }
    }

    // Retour demandé : confirme si saisies en cours, sinon quitte directement.
    val requestBack: () -> Unit = {
        focusManager.clearFocus()
        if (hasChanges) showDiscardConfirm = true else dismissAndBack()
    }
    // Intercepte aussi le retour système / geste prédictif quand il y a des saisies.
    BackHandler(enabled = hasChanges) { focusManager.clearFocus(); showDiscardConfirm = true }

    // Rangée « Fréquentes » : seulement à la création (en modification, la catégorie est déjà choisie).
    val frequentIcons = remember {
        if (task == null) FrequentIcons.frequent(viewModel.creationIconHistory(), taskIconOptions.map { it.key })
        else emptyList()
    }

    val taskHour = notifHour.takeIf { it in 0..23 } ?: NotificationPreference.getHour(context)
    val effectiveAdvance = notifAdvance.ifEmpty { NotificationPreference.getAdvance(context) }
    val scheduled = recurrenceType != "ONE_SHOT" || oneShotHasDate
    val window = remember(task, recurrenceType, intervalText, weekDays, monthDays, startDayToSave,
        targetDate, taskHour, options.dueMinute, firstDueApplies) {
        val interval = when (recurrenceType) {
            "DAYS" -> intervalText.toIntOrNull()?.coerceAtLeast(1) ?: 1
            "WEEKLY" -> 7
            "MONTHLY" -> 30
            "YEARLY" -> 365
            else -> 0
        }
        val base = task ?: Task(title = "", intervalDays = interval, iconKey = "", lastDoneAt = 0L)
        val last = when {
            task != null && (task.lastDoneAt > 0 || startDayToSave != null) -> task.lastDoneAt
            recurrenceType == "ONE_SHOT" || startDayToSave != null -> 0L
            firstDueApplies -> com.pulsetask.app.data.TaskTransfer.lastDoneForFirstDue(
                recurrenceType, interval, weekDays, monthDays, receivedFirstDue)
            else -> System.currentTimeMillis()
        }
        val candidate = base.copy(intervalDays = interval, recurrenceType = recurrenceType,
            weekDays = weekDays, monthDays = monthDays, recurrenceStartDay = startDayToSave,
            targetDate = if (recurrenceType == "ONE_SHOT") targetDate else 0L, dateZone = "",
            lastDoneAt = last, notifyHour = taskHour, options = options)
        val normalized = TaskRules.normalizeOnSave(task, candidate)
        previewWindow(if (task != null && normalized.targetDate == task.targetDate && task.targetDate > 0L)
            normalized.copy(dateZone = task.dateZone) else normalized)
    }
    val conflict = scheduled && options.delivery != com.pulsetask.app.data.Delivery.NONE &&
        window.conflict(com.pulsetask.app.data.EarlyOffset.parse(effectiveAdvance)) != null
    val isValid = title.isNotBlank() && !conflict && when (recurrenceType) {
        "DAYS"     -> intervalText.toIntOrNull()?.let { it > 0 } == true
        "WEEKLY"   -> weekDays != 0
        "MONTHLY"  -> monthDays != 0
        "YEARLY"   -> true
        "ONE_SHOT" -> !oneShotHasDate || targetDate > 0L
        else       -> false
    }

    // Un 2ᵉ appui rapide sur ✓ ou sur « Supprimer » pendant la fermeture du formulaire recréait la
    // tâche (doublon) ou empilait deux « Annuler » de suppression : une seule action par formulaire.
    var actionDone by remember { mutableStateOf(false) }
    val onSave: () -> Unit = save@{
        if (actionDone) return@save
        actionDone = true
        val days = when (recurrenceType) {
            "WEEKLY"   -> 7
            "MONTHLY"  -> 30
            "YEARLY"   -> 365
            "ONE_SHOT" -> 0
            else       -> intervalText.toInt()
        }
        val dueDate = if (recurrenceType == "ONE_SHOT") targetDate else 0L
        val checklistToSave = cleanedChecklist.mapIndexed { i, item ->
            ChecklistItem(taskId = task?.id ?: 0, label = item.label, isChecked = item.isChecked, position = i)
        }
        if (task == null) {
            viewModel.addTask(
                title.trim(), days, selectedIcon, note.trim(),
                recurrenceType, weekDays, monthDays, isDisabled, dueDate, notifHour, notifAdvance,
                attachmentFileName, checklistToSave,
                firstDueAt = if (firstDueApplies) receivedFirstDue else 0L,
                recurrenceStartDay = startDayToSave, options = options
            )
        } else {
            // Le report éventuel (snoozedUntil) n'est effacé que si l'échéance change vraiment
            // (autre date, autre règle) : décidé par TaskRules.normalizeOnSave dans le ViewModel.
            viewModel.updateTask(task.copy(
                title = title.trim(), intervalDays = days, iconKey = selectedIcon, note = note.trim(),
                recurrenceType = recurrenceType, weekDays = weekDays, monthDays = monthDays,
                isDisabled = isDisabled, targetDate = dueDate, notifyHour = notifHour,
                notifyAdvance = notifAdvance, attachmentFileName = attachmentFileName,
                recurrenceStartDay = startDayToSave, options = options
            ), checklist = if (checklistChanged) checklistToSave else null)
        }
        dismissAndBack()
    }

    val locale = java.util.Locale.ENGLISH
    val basePreview = recurrencePreviewText(
        resources, stringResource(R.string.rec_and),
        recurrenceType, intervalText, weekDayOptions, weekDays, monthDays, oneShotHasDate, targetDate
    )
    val recurrencePreview = if (firstDueApplies)
        basePreview + " · " + stringResource(R.string.share_next_due, formatShortDay(receivedFirstDue, locale))
    else basePreview

    if (showStartPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = recurrenceStartDay?.times(86_400_000L)
                ?: DateLogic.utcPickerMillisForLocalDay(System.currentTimeMillis())
        )
        DatePickerDialog(
            onDismissRequest = { showStartPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    recurrenceStartDay = state.selectedDateMillis?.let { Math.floorDiv(it, 86_400_000L) }
                    showStartPicker = false
                }) { Text(stringResource(R.string.btn_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showStartPicker = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        ) { DatePicker(state = state) }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            // Le DatePicker attend du UTC : le JOUR local de la date (ou d'aujourd'hui) converti en minuit UTC.
            // (Avant : on lui passait le minuit local tel quel → il s'ouvrait sur la VEILLE en France.)
            initialSelectedDateMillis = DateLogic.utcPickerMillisForLocalDay(
                if (targetDate > 0L) targetDate else System.currentTimeMillis()
            )
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { targetDate = DateLogic.localMidnightFromUtcDatePicker(it); oneShotHasDate = true }
                    showDatePicker = false
                }) { Text(stringResource(R.string.btn_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        ) { DatePicker(state = state) }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.form_delete_title)) },
            text  = { Text(stringResource(R.string.form_delete_message, task?.title ?: "")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!actionDone) {
                            actionDone = true
                            task?.let { viewModel.deleteTaskWithUndo(it) }
                            dismissAndBack()
                        }
                    },
                    colors  = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.btn_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    if (showHistory && task != null) {
        TaskHistoryDialog(task = task, onDismiss = { showHistory = false }, vm = viewModel)
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.form_discard_title)) },
            text  = { Text(stringResource(R.string.form_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = { discardUnsavedAttachment(); showDiscardConfirm = false; dismissAndBack() },
                    colors  = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.btn_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    Scaffold(
        topBar = {
              TopAppBar(
                  title = { Text(stringResource(if (task == null) R.string.form_new_task else R.string.form_edit_task)) },
                  navigationIcon = {
                      IconButton(onClick = requestBack) {
                          Icon(Icons.AutoMirrored.Filled.ArrowBack,
                              contentDescription = stringResource(R.string.cd_back),
                              tint = MaterialTheme.colorScheme.onPrimaryContainer)
                      }
                  },
                  actions = {
                      IconButton(onClick = onSave, enabled = isValid) {
                          Icon(Icons.Filled.Check,
                              contentDescription = stringResource(R.string.btn_confirm),
                              tint = if (isValid) MaterialTheme.colorScheme.onPrimaryContainer
                                     else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f))
                      }
                  },
                  colors = TopAppBarDefaults.topAppBarColors(
                      containerColor    = MaterialTheme.colorScheme.background,
                      titleContentColor = MaterialTheme.colorScheme.onBackground,
                      navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                  )
              )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = PulseTaskLayout.contentWidth)
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = PulseTaskLayout.pagePadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (fromShare) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.MoveToInbox, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.form_received_banner) +
                                if (senderOutdated) "\n" + stringResource(R.string.transfer_sender_outdated) else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text(stringResource(R.string.form_title_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(titleFocusRequester)
                    )
                    TaskNote(noteField) { noteField = it }
                }
            }

            var iconsOpen by rememberSaveable { mutableStateOf(false) }
            val iconLabel = taskIconOptions.firstOrNull { it.key == selectedIcon }?.labelResId
            var attachOpen by rememberSaveable { mutableStateOf(false) }
            val addItem: () -> Unit = {
                focusManager.clearFocus()
                val item = FormChecklistItem(nextItemKey++, "", false)
                checklist = checklist + item
                focusItemKey = item.key
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { focusManager.clearFocus(); iconsOpen = true },
                    label = { Text("Icon") }, leadingIcon = {
                        Icon(taskIcon(selectedIcon), iconLabel?.let { stringResource(it) }, Modifier.size(18.dp))
                    })
                if (checklist.isEmpty()) AssistChip(onClick = addItem,
                    label = { Text("Checklist") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) })
                if (attachmentFileName == null && !processingPhoto) {
                    AssistChip(onClick = { focusManager.clearFocus(); attachOpen = true },
                        label = { Text("Photo") }, leadingIcon = { Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp)) })
                }
            }
            if (iconsOpen) AlertDialog(onDismissRequest = { iconsOpen = false }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    IconPicker(selectedIcon, frequentKeys = frequentIcons) {
                        selectedIcon = it
                        iconsOpen = false
                    }
                }
            }, confirmButton = { TextButton(onClick = { iconsOpen = false }) { Text("Cancel") } })

            // ── Liste (checklist) ─────────────────────────────────────────
            if (checklist.isNotEmpty()) Text(stringResource(R.string.form_checklist_label), style = MaterialTheme.typography.labelMedium)
            checklist.forEachIndexed { index, item ->
                key(item.key) {
                    ChecklistItemRow(
                        item           = item,
                        requestFocus   = focusItemKey == item.key,
                        onFocusHandled = { focusItemKey = null },
                        onLabelChange  = { text ->
                            if ('\n' in text) {
                                // Texte collé sur plusieurs lignes : un article par ligne, sans les
                                // signes de liste d'un message reçu (« - Lait », « ✓ Pain » coché).
                                val parts = text.split('\n').map { SharedText.parseItem(it) ?: DraftItem(it.trim(), false) }
                                val extra = parts.drop(1).filter { it.label.isNotEmpty() }
                                checklist = checklist.flatMap { existing ->
                                    if (existing.key == item.key)
                                        listOf(existing.copy(label = parts.first().label)) +
                                            extra.map { FormChecklistItem(nextItemKey++, it.label, it.checked) }
                                    else listOf(existing)
                                }
                            } else {
                                checklist = checklist.map { if (it.key == item.key) it.copy(label = text) else it }
                            }
                        },
                        onNext = {
                            if (item.label.isBlank()) {
                                checklist = checklist.filter { it.key != item.key }
                                focusManager.clearFocus()
                            } else {
                                val newItem = FormChecklistItem(nextItemKey++, "", false)
                                checklist = checklist.toMutableList().apply { add(index + 1, newItem) }
                                focusItemKey = newItem.key
                            }
                        },
                        onRemove = { checklist = checklist.filter { it.key != item.key } },
                        // Flèches seulement à partir de 2 éléments ; ↑ grisé sur le premier, ↓ sur le dernier.
                        showMoveButtons = checklist.size > 1,
                        canMoveUp       = index > 0,
                        canMoveDown     = index < checklist.lastIndex,
                        onMoveUp   = { checklist = checklist.toMutableList().apply { add(index - 1, removeAt(index)) } },
                        onMoveDown = { checklist = checklist.toMutableList().apply { add(index + 1, removeAt(index)) } }
                    )
                }
            }
            if (checklist.isNotEmpty()) FilledTonalButton(onClick = addItem, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.form_checklist_add))
            }

            // ── Pièce jointe (photo) ──────────────────────────────────────
            // Tâche reçue par QR code qui avait une photo : à reprendre sur l'écran de l'expéditeur,
            // avec le bouton « Prendre une photo » juste en dessous.
            if (photoExpected && attachmentFileName == null && !processingPhoto) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.form_photo_expected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (attachOpen) {
                val choices = listOfNotNull(stringResource(R.string.form_attachment_gallery),
                    if (hasCamera) stringResource(R.string.form_attachment_camera) else null)
                SettingsChoices(R.string.form_attachment_label, choices, onDismiss = { attachOpen = false }) {
                    attachOpen = false
                    if (it == 0) galleryLauncher.launchOrToast(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    else onTakePhoto()
                }
            }
            if (processingPhoto || attachmentFileName != null) AttachmentPreview(
                fileName   = attachmentFileName,
                processing = processingPhoto,
                onRemove   = {
                    // Photo ajoutée pendant cette session, jamais enregistrée : personne d'autre ne
                    // la référence, on la supprime tout de suite (avant : orpheline si on en
                    // choisissait une autre ensuite). Celle déjà enregistrée n'est supprimée
                    // qu'à l'enregistrement (cf. onSave), un abandon doit la garder.
                    val current = attachmentFileName
                    if (current != null && current != originalAttachmentFileName) {
                        AttachmentStorage.delete(context, current)
                    }
                    attachmentFileName = null
                }
            )

            // ── Récurrence ──────────────────────────────────────────────
            val changeTime: (Int, Int) -> Unit = { h, m -> notifHour = h; options = options.copy(dueMinute = m) }
            SettingsPanel(R.string.task_schedule_title) {
                RecurrencePicker(
                    recurrenceType = recurrenceType,
                    onRule = { key, interval, week, month ->
                        focusManager.clearFocus()
                        recurrenceType = key
                        intervalText = interval
                        weekDays = week
                        monthDays = month
                    },
                    intervalText = intervalText,
                    weekDayOptions = weekDayOptions,
                    weekDays = weekDays,
                    monthDays = monthDays,
                    oneShotHasDate  = oneShotHasDate,
                    targetDate      = targetDate,
                    todayMillis     = todayMillis,
                    tomorrowMillis  = tomorrowMillis,
                    onPickToday     = { focusManager.clearFocus(); oneShotHasDate = true; targetDate = todayMillis },
                    onPickFixedDate = { focusManager.clearFocus(); showDatePicker = true },
                    onCalculate = { result ->
                        focusManager.clearFocus()
                        oneShotHasDate = true
                        targetDate = result.toLocalDate().atStartOfDay(result.zone).toInstant().toEpochMilli()
                        changeTime(result.hour, result.minute)
                    },
                    onPickSomeday   = { focusManager.clearFocus(); oneShotHasDate = false; targetDate = 0L },
                    preview = recurrencePreview
                )

                if (recurrenceType != "ONE_SHOT") {
                    val dateLabel = recurrenceStartDay?.let { day ->
                        java.time.LocalDate.ofEpochDay(day).format(
                            java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                                .withLocale(locale)
                        )
                    }
                    Surface(
                        onClick = { focusManager.clearFocus(); showStartPicker = true },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Filled.CalendarToday, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.recurrence_start), style = MaterialTheme.typography.labelMedium)
                                Text(dateLabel ?: stringResource(R.string.recurrence_pick_start),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (dateLabel == null) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface)
                            }
                            if (dateLabel != null) {
                                IconButton(onClick = { recurrenceStartDay = null }) {
                                    Icon(Icons.Filled.Close, stringResource(R.string.recurrence_remove_start))
                                }
                            }
                        }
                    }
                }

                if (recurrenceType != "ONE_SHOT" || oneShotHasDate) TaskTimeField(taskHour, options.dueMinute, changeTime)
            }
            if (recurrenceType != "ONE_SHOT" || oneShotHasDate) {
                SettingsPanel(R.string.task_alerts) {
                    ReminderEditor(
                        hour = taskHour,
                        advance = effectiveAdvance,
                        options = options,
                        onTime = changeTime, showTime = false, window = window,
                        onAdvance = { notifAdvance = it },
                        onOptions = { options = it }
                    )
                }
            }
            if (recurrenceType == "ONE_SHOT") {
                CompletionEditor(options.archiveAfterDays, options.trashOnCompletion) { delay, trash ->
                    options = options.copy(archiveAfterDays = delay, trashOnCompletion = trash)
                }
            }

            // ── Actions sur tâche existante ───────────────────────────────
            if (task != null) {
                TaskFormActions(
                    isDisabled    = isDisabled,
                    showHistory   = task.recurrenceType != "ONE_SHOT",
                    onDelete      = { showDeleteConfirm = true },
                    onTogglePause = { isDisabled = !isDisabled },
                    onDuplicate   = {
                        focusManager.clearFocus()
                        viewModel.duplicateTask(task, onCreated = onDuplicated)
                    },
                    onShowHistory = { showHistory = true }
                )
            }

        }
    }
}

/** Un fichier se sauvegarde par son chemin. */
private val FileSaver: Saver<java.io.File?, String> = Saver(
    save = { it?.path },
    restore = { java.io.File(it) }
)

/** Règle de récurrence comparable (l'intervalle ne compte que pour « tous les N jours »). */
private fun recurrenceRuleKey(type: String, intervalText: String, weekDays: Int, monthDays: Int): String =
    "$type|${if (type == "DAYS") intervalText.trim() else ""}|$weekDays|$monthDays"
