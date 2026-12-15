// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pulsetask.app.notification.MidnightScheduler
import com.pulsetask.app.notification.NotificationHelper
import com.pulsetask.app.notification.SomedayDigestScheduler
import com.pulsetask.app.ui.CalendarScreen
import com.pulsetask.app.ui.MainScreen
import com.pulsetask.app.ui.SettingsScreen
import com.pulsetask.app.ui.TaskActionScreen
import com.pulsetask.app.ui.TaskFormScreen
import com.pulsetask.app.ui.theme.AppTheme
import com.pulsetask.app.ui.theme.PulseTaskTheme
import com.pulsetask.app.ui.theme.ThemePreference
import com.pulsetask.app.ui.theme.preparePulseSplash
import com.pulsetask.app.viewmodel.TaskViewModel

private const val FORM_ROUTE = "taskForm?taskId={taskId}&icon={icon}&shared={shared}"

/** Extra d'ouverture depuis la tuile ou le titre du widget : liste sur le filtre « Aujourd'hui »
 *  s'il y a des tâches en retard ou du jour (cf. TaskViewModel.openTodayIfAny). */
const val OPEN_TODAY_EXTRA = "open_today"

class MainActivity : ComponentActivity() {

    // États partagés entre onCreate et onNewIntent (ouverture depuis le widget)
    private val openTaskIdState  = mutableStateOf<Int?>(null)
    private val openAddState     = mutableStateOf(false)
    private val openSomedayState = mutableStateOf(false)
    private val openTodayState   = mutableStateOf(false)
    // « Partager vers PulseTask » : contenu reçu, transmis au ViewModel une fois l'écran prêt
    private val incomingShareState = mutableStateOf<IncomingShare?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withEnglishResources())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) preparePulseSplash()
        enableEdgeToEdge()
        NotificationHelper.createChannel(this)
        MidnightScheduler.schedule(this, keepExisting = true)
        SomedayDigestScheduler.schedule(this, keepExisting = true)

        // La permission notifications est demandée au premier ajout de tâche (cf. MainScreen)

        // Seulement au VRAI lancement : après une rotation (ou la mort du process), l'activité est
        // recréée avec le MÊME intent — le relire rejouait l'ouverture de la tâche par-dessus
        // l'écran où l'utilisateur était allé ensuite (formulaire compris, perdu). Idem pour une
        // relance depuis les apps récentes, qui redonne l'intent d'origine.
        if (savedInstanceState == null &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            readIntentExtras(intent)
        }

        setContent {
            var appTheme by remember { mutableStateOf(ThemePreference.get(applicationContext)) }
            PulseTaskTheme(appTheme = appTheme) {
                val navController = rememberNavController()
                val vm: TaskViewModel = viewModel()

                // Ouverture depuis le widget, une notification ou le raccourci — déclenchée au
                // niveau racine, donc fonctionne quel que soit l'écran courant
                val openTaskId = openTaskIdState.value
                LaunchedEffect(openTaskId) {
                    if (openTaskId != null) {
                        navController.openFromOutside("taskAction/$openTaskId")
                        openTaskIdState.value = null
                    }
                }
                val openAdd = openAddState.value
                LaunchedEffect(openAdd) {
                    if (openAdd) {
                        navController.openFromOutside("taskForm")
                        openAddState.value = false
                    }
                }
                // Digest "Un jour" (notif mensuelle) : retour à la liste, puis MainScreen déroule
                // jusqu'à la section (le signal reste en attente tant que la liste n'est pas affichée).
                // Avant, FLAG_ACTIVITY_CLEAR_TASK recréait toute l'activité pour y arriver.
                val openSomeday = openSomedayState.value
                LaunchedEffect(openSomeday) {
                    if (openSomeday) {
                        vm.setCategoryFilter(null)   // aucun filtre ne doit masquer la section « Un jour »
                        navController.openFromOutside(null)
                    }
                }
                // Tuile / titre du widget : retour à la liste (sauf formulaire en cours, cf.
                // openFromOutside), sur « Aujourd'hui » s'il y a des tâches en retard ou du jour.
                val openToday = openTodayState.value
                LaunchedEffect(openToday) {
                    if (openToday) {
                        vm.openTodayIfAny()
                        navController.openFromOutside(null)
                        openTodayState.value = false
                    }
                }

                // « Partager vers PulseTask » : le ViewModel prépare la tâche reçue (copie de la photo),
                // puis le formulaire de création s'ouvre, rempli. Rien n'est enregistré sans ✓.
                val incomingShare = incomingShareState.value
                LaunchedEffect(incomingShare) {
                    if (incomingShare != null) {
                        vm.receiveShare(incomingShare.text, incomingShare.subject, incomingShare.image)
                        incomingShareState.value = null
                    }
                }
                // Au lancement à froid, cet effet peut être lancé deux fois avec la même valeur : on
                // relit le signal du ViewModel (pas la valeur capturée), sinon un 2ᵉ formulaire, vide,
                // s'empilait sur le bon.
                val openSharedForm by vm.openSharedForm.collectAsState()
                LaunchedEffect(openSharedForm) {
                    if (vm.openSharedForm.value) {
                        vm.sharedFormOpened()
                        navController.openFromOutside("taskForm?shared=true")
                    }
                }

                NavHost(navController = navController, startDestination = "main") {
                    // Chaque action de navigation passe par `entry.ifActive` : cf. ifActive plus bas.
                    composable("main") { entry ->
                        MainScreen(
                            viewModel         = vm,
                            onOpenArchive = { entry.ifActive { navController.navigate("archive") } },
                            onOpenSettings    = { entry.ifActive { navController.navigate("settings") } },
                            onOpenCalendar    = { entry.ifActive { navController.navigate("calendar") } },
                            // Liste filtrée sur une catégorie : elle est présélectionnée dans le formulaire.
                            onAddTask         = { entry.ifActive {
                                val icon = vm.selectedCategory.value
                                navController.navigate(if (icon != null) "taskForm?icon=$icon" else "taskForm")
                            } },
                            onEditTask        = { id -> entry.ifActive { navController.navigate("taskForm?taskId=$id") } },
                            onOpenTaskAction  = { id -> entry.ifActive { navController.navigate("taskAction/$id") } },
                            scrollToSomeday   = openSomedayState.value,
                            onScrolledToSomeday = { openSomedayState.value = false }
                        )
                    }
                    composable("archive") { entry ->
                        com.pulsetask.app.ui.ArchiveScreen(vm) { entry.ifActive { navController.popBackStack() } }
                    }
                    composable("calendar") { entry ->
                        CalendarScreen(
                            viewModel  = vm,
                            onBack     = { entry.ifActive { navController.popBackStack() } },
                            onEditTask = { id -> entry.ifActive { navController.navigate("taskForm?taskId=$id") } },
                            onOpenTaskAction = { id -> entry.ifActive { navController.navigate("taskAction/$id") } }
                        )
                    }
                    composable(
                        route = FORM_ROUTE,
                        arguments = listOf(navArgument("taskId") {
                            // Sentinelle « pas d'id » = Int.MIN_VALUE (et pas -1) : les tâches du mode démo
                            // ont des ids négatifs qui doivent s'ouvrir comme de vraies tâches.
                            type = NavType.IntType; defaultValue = Int.MIN_VALUE
                        }, navArgument("icon") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        }, navArgument("shared") {
                            type = NavType.BoolType; defaultValue = false
                        })
                    ) { backStackEntry ->
                        val id = backStackEntry.arguments?.getInt("taskId") ?: Int.MIN_VALUE
                        // Tâche reçue d'un partage (seulement à la création du formulaire : ensuite, ses
                        // champs sont restaurés par rememberSaveable, rotation comprise).
                        val shared = backStackEntry.arguments?.getBoolean("shared") == true
                        val draft = if (shared) vm.receivedDraft() else null
                        TaskFormScreen(
                            viewModel = vm,
                            taskId    = if (id != Int.MIN_VALUE) id else null,
                            presetIconKey = backStackEntry.arguments?.getString("icon"),
                            draft     = draft,
                            onBack    = { backStackEntry.ifActive { navController.popBackStack() } }
                        )
                    }
                    composable(
                        route = "taskAction/{taskId}",
                        arguments = listOf(navArgument("taskId") { type = NavType.IntType })
                    ) { backStackEntry ->
                        val id = backStackEntry.arguments?.getInt("taskId") ?: -1
                        TaskActionScreen(
                            viewModel = vm,
                            taskId    = id,
                            onBack    = { backStackEntry.ifActive { navController.popBackStack() } },
                            // Tâche introuvable (supprimée) : retour même pendant l'animation d'arrivée.
                            onTaskMissing = { navController.popBackStack() },
                            onEdit    = { eid ->
                                backStackEntry.ifActive {
                                    navController.navigate("taskForm?taskId=$eid") {
                                        popUpTo("taskAction/{taskId}") { inclusive = true }
                                    }
                                }
                            }
                        )
                    }
                    composable("settings") { entry ->
                        SettingsScreen(
                            viewModel     = vm,
                            currentTheme  = appTheme,
                            onThemeChange = { newTheme: AppTheme ->
                                ThemePreference.set(applicationContext, newTheme)
                                appTheme = newTheme
                                vm.refreshWidget()   // sinon le widget gardait l'ancien thème
                            },
                            onBack = { entry.ifActive { navController.popBackStack() } }
                        )
                    }
                }
                // Transfert par QR code : QR d'une version plus récente (refus, il faut se mettre à
                // jour) ou image sans QR code de tâche. Affiché quel que soit l'écran.
                when (val message = vm.transferMessage.collectAsState().value) {
                    is TaskViewModel.TransferMessage.TooNew -> AlertDialog(
                        onDismissRequest = { vm.transferMessageShown() },
                        title = { Text(stringResource(R.string.transfer_update_title)) },
                        text  = { Text(stringResource(R.string.transfer_too_new, message.appVersion)) },
                        confirmButton = {
                            TextButton(onClick = { vm.transferMessageShown() }) { Text(stringResource(R.string.btn_ok)) }
                        }
                    )
                    TaskViewModel.TransferMessage.NotFound -> LaunchedEffect(message) {
                        Toast.makeText(this@MainActivity, R.string.scan_not_found, Toast.LENGTH_LONG).show()
                        vm.transferMessageShown()
                    }
                    null -> {}
                }
                // Version de test : bande orange en haut de tous les écrans.
            }
        }
    }

    /** Une navigation déclenchée par un écran (flèche retour, bouton…) n'a lieu que si cet écran est
     *  encore l'écran actif (RESUMED). Un 2ᵉ appui rapide arrivait pendant l'animation de sortie :
     *  un double « retour » dépilait AUSSI la liste → plus aucun écran, écran blanc (bug signalé le
     *  2026-10-11) ; un double « ouvrir » empilait deux fois le même écran. */
    private inline fun NavBackStackEntry.ifActive(action: () -> Unit) {
        if (lifecycle.currentState == Lifecycle.State.RESUMED) action()
    }

    /** Ouverture demandée de l'extérieur ([route], ou la liste si null) : on repart de la liste,
     *  SAUF si un formulaire est ouvert dans la pile — on empile alors par-dessus, pour ne jamais
     *  jeter une saisie en cours sans confirmation (au retour, le formulaire est intact). */
    private fun NavHostController.openFromOutside(route: String?) {
        val formOpen = runCatching { getBackStackEntry(FORM_ROUTE) }.isSuccess
        if (route == null) {
            if (!formOpen) popBackStack("main", inclusive = false)
            return
        }
        navigate(route) { if (!formOpen) popUpTo("main") }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntentExtras(intent)
    }

    private fun readIntentExtras(intent: Intent?) {
        intent ?: return
        intent.getIntExtra("task_id", -1).takeIf { it != -1 }?.let { openTaskIdState.value = it }
        if (intent.getBooleanExtra("open_add", false)) openAddState.value = true
        if (intent.getBooleanExtra(NotificationHelper.OPEN_SOMEDAY_EXTRA, false)) {
            openSomedayState.value = true
        }
        if (intent.getBooleanExtra(OPEN_TODAY_EXTRA, false)) openTodayState.value = true
        if (intent.action == Intent.ACTION_SEND) {
            val image = if (intent.type?.startsWith("image/") == true)
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else null
            incomingShareState.value = IncomingShare(
                text    = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
                subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                image   = image
            )
        }
    }
}

/** Contenu reçu par « Partager vers PulseTask ». */
private class IncomingShare(val text: String?, val subject: String?, val image: Uri?)
