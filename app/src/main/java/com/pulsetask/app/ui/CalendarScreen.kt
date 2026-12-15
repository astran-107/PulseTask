// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsetask.app.R
import com.pulsetask.app.ui.theme.PulseTaskLayout
import com.pulsetask.app.data.AppPreference
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskHistory
import com.pulsetask.app.data.isOneShotDone
import com.pulsetask.app.viewmodel.TaskViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    viewModel: TaskViewModel = viewModel(),
    onBack: () -> Unit = {},
    onEditTask: (Int) -> Unit = {},
    onOpenTaskAction: (Int) -> Unit = {}
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    // Même règle que la liste principale (MainScreen.openTask) : une tâche active ouvre la page
    // d'actions, une tâche en pause ou terminée le formulaire ; le picto ouvre le formulaire.
    val openTask: (Task) -> Unit = { t ->
        if (!t.isDisabled && !t.isOneShotDone) onOpenTaskAction(t.id)
        else onEditTask(t.id)
    }
    // Historique en continu (avant : lu une seule fois à l'ouverture de l'écran — un « Fait » depuis
    // la notification pendant que le calendrier restait affiché ne s'y voyait pas).

    val dayStart by viewModel.currentDay.collectAsStateWithLifecycle()
    val today = remember(dayStart) { Calendar.getInstance().apply { timeInMillis = dayStart } }
    val todayKey = today.get(Calendar.YEAR) * 1000 + today.get(Calendar.DAY_OF_YEAR)
    // Sauvegardés : une rotation ne ramène plus au mois courant.
    var displayedYear  by rememberSaveable { mutableIntStateOf(today.get(Calendar.YEAR)) }
    var displayedMonth by rememberSaveable { mutableIntStateOf(today.get(Calendar.MONTH)) }
    var selectedDay    by rememberSaveable { mutableStateOf<Int?>(today.get(Calendar.DAY_OF_MONTH)) }

    val firstOfMonth = remember(displayedYear, displayedMonth, dayStart) {
        Calendar.getInstance().apply { clear(); set(displayedYear, displayedMonth, 1) }
    }
    val start = firstOfMonth.timeInMillis
    val end = remember(start, dayStart) {
        minOf(dayStart, (firstOfMonth.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis)
    }
    val historyEntries = key(start, end) {
        if (start >= end) emptyList() else remember(viewModel, start, end) {
            viewModel.historyBetween(start, end)
        }.collectAsStateWithLifecycle(initialValue = emptyList<TaskHistory>()).value
    }
    val firstUpcomingDay = when {
        start > dayStart -> 1
        displayedYear == today.get(Calendar.YEAR) && displayedMonth == today.get(Calendar.MONTH) ->
            today.get(Calendar.DAY_OF_MONTH)
        else -> 32
    }

    val dayMap: Map<Int, List<Task>> = remember(tasks, historyEntries, displayedYear, displayedMonth, todayKey) {
        val map = mutableMapOf<Int, MutableList<Task>>()
        if (historyEntries.isNotEmpty()) {
            val taskById = tasks.orEmpty().associateBy { it.id }
            val date = Calendar.getInstance()
            historyEntries.forEach { entry ->
                date.timeInMillis = entry.doneAt
                val day = date.get(Calendar.DAY_OF_MONTH)
                taskById[entry.taskId]?.let { map.getOrPut(day) { mutableListOf() }.add(it) }
            }
        }
        if (firstUpcomingDay <= 31) tasks.orEmpty().forEach { task ->
            if (task.isDisabled || task.isOneShotDone) return@forEach
            task.occurrencesInMonth(displayedYear, displayedMonth).forEach { day ->
                if (day >= firstUpcomingDay) map.getOrPut(day) { mutableListOf() }.add(task)
            }
        }
        map
    }

    val monthLabel = remember(displayedYear, displayedMonth) {
        val locale = Locale.ENGLISH
        val cal = firstOfMonth
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale,"MMMM yyyy"), locale).format(cal.time)
            .replaceFirstChar { it.uppercase() }
    }

    Scaffold(
        topBar = {
              TopAppBar(
                  title = { Text(stringResource(R.string.menu_calendar)) },
                  navigationIcon = {
                      IconButton(onClick = onBack) {
                          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back),
                              tint = MaterialTheme.colorScheme.onPrimaryContainer)
                      }
                  },
                  colors = TopAppBarDefaults.topAppBarColors(
                      containerColor    = MaterialTheme.colorScheme.background,
                      titleContentColor = MaterialTheme.colorScheme.onBackground
                  )
              )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)
            .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 530.dp).fillMaxWidth()
            .padding(horizontal = PulseTaskLayout.pagePadding)) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                // ── Navigation mois ────────────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        if (displayedMonth == 0) { displayedMonth = 11; displayedYear-- }
                        else displayedMonth--
                        selectedDay = null
                    }) { Icon(Icons.Filled.ChevronLeft, contentDescription = stringResource(R.string.calendar_previous_month)) }
    
                    Text(monthLabel, style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary)
    
                    IconButton(onClick = {
                        if (displayedMonth == 11) { displayedMonth = 0; displayedYear++ }
                        else displayedMonth++
                        selectedDay = null
                    }) { Icon(Icons.Filled.ChevronRight, contentDescription = stringResource(R.string.calendar_next_month)) }
                }
    
                Spacer(Modifier.height(8.dp))
    
                // ── En-têtes des jours de semaine (Lun → Dim) ───────────────────
                val dayNames = stringArrayResource(R.array.day_short_names)
                val mondayFirst = listOf(2, 3, 4, 5, 6, 7, 1) // Calendar.DAY_OF_WEEK : Lun..Dim
                Row(modifier = Modifier.fillMaxWidth()) {
                    mondayFirst.forEach { dow ->
                        Text(
                            text = dayNames[dow],
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
    
                Spacer(Modifier.height(4.dp))
    
                // ── Grille du mois ───────────────────────────────────────────────

                val daysInMonth  = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
                val leadingBlanks = (firstOfMonth.get(Calendar.DAY_OF_WEEK) + 5) % 7 // 0 = lundi
                val totalCells = leadingBlanks + daysInMonth
                val rows = (totalCells + 6) / 7
    
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (row in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (col in 0 until 7) {
                                val cellIndex = row * 7 + col
                                val day = cellIndex - leadingBlanks + 1
                                if (day in 1..daysInMonth) {
                                    CalendarDayCell(
                                        day       = day,
                                        selected  = selectedDay == day,
                                        isToday   = displayedYear == today.get(Calendar.YEAR) &&
                                                    displayedMonth == today.get(Calendar.MONTH) &&
                                                    day == today.get(Calendar.DAY_OF_MONTH),
                                        dotColors = dayMap[day].orEmpty().map { calendarDotColor(it.recurrenceType) },
                                        modifier  = Modifier.weight(1f),
                                        onClick   = { selectedDay = day }
                                    )
                                } else {
                                    Box(modifier = Modifier.weight(1f).aspectRatio(1f))
                                }
                            }
                        }
                    }
                }
    
                Spacer(Modifier.height(12.dp))

                }
            }
            // ── Légende ──────────────────────────────────────────────────────
            FlowRow(modifier = Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LegendDot(calendarDotColor("DAYS"), stringResource(R.string.form_recurrence_days))
                LegendDot(calendarDotColor("WEEKLY"), stringResource(R.string.form_recurrence_weekly))
                LegendDot(calendarDotColor("MONTHLY"), stringResource(R.string.form_recurrence_monthly))
                LegendDot(calendarDotColor("ONE_SHOT"), stringResource(R.string.form_recurrence_oneshot))
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            // ── Détail du jour sélectionné — calendrier et légende restent fixes,
            //    seule cette zone défile (ascenseur autonome). ─────────────────
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val day = selectedDay
                if (day == null) {
                    Text(
                        text  = stringResource(R.string.calendar_pick_day_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                } else {
                    // distinctBy : filet de sécurité si une tâche a 2 entrées d'historique le même
                    // jour (ex. "Fait" tapé sur la notif ET dans l'appli) — sinon même clé 2x → crash.
                    val dayTasks = dayMap[day].orEmpty().distinctBy { it.id }
                    val dateLabel = remember(day, displayedYear, displayedMonth) {
                        val cal = Calendar.getInstance().apply { clear(); set(displayedYear, displayedMonth, day) }
                        val locale = Locale.ENGLISH
                        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale,"EEEE d MMMM"), locale)
                            .format(cal.time)
                            .replaceFirstChar { it.uppercase() }
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text  = dateLabel,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                        )
                        if (dayTasks.isEmpty()) {
                            Text(
                                text  = stringResource(R.string.calendar_no_tasks_day),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyColumn(modifier = Modifier.weight(1f)) {
                                items(dayTasks, key = { it.id }) { task ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { openTask(task) },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Picto = raccourci vers le formulaire (zone tactile 48 dp),
                                        // comme sur les cartes de la liste.
                                        IconButton(onClick = {
                                            AppPreference.countEditShortcutUse(context)
                                            onEditTask(task.id)
                                        }) {
                                            Icon(
                                                imageVector = taskIcon(task.iconKey),
                                                contentDescription = stringResource(R.string.action_edit),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Text(task.title, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun calendarDotColor(recurrenceType: String): Color {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (recurrenceType) {
        "DAYS"    -> if (isDark) Color(0xFF81C784) else Color(0xFF246B43)
        "WEEKLY"  -> if (isDark) Color(0xFFD8BD83) else Color(0xFF82683A)
        "MONTHLY" -> if (isDark) Color(0xFFB39DDB) else Color(0xFF7E57C2)
        else      -> MaterialTheme.colorScheme.primary
    }
}

@Composable
private fun CalendarDayCell(
    day: Int,
    selected: Boolean,
    isToday: Boolean,
    dotColors: List<Color>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = MaterialTheme.colorScheme
    val background = when {
        selected -> palette.primary
        isToday -> palette.primaryContainer
        else -> Color.Transparent
    }
    val foreground = when {
        selected -> palette.onPrimary
        isToday -> palette.onPrimaryContainer
        else -> palette.onSurface
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(background)
            .selectable(selected, role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text  = day.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isToday) androidx.compose.ui.text.font.FontWeight.Bold else null,
            color = foreground
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
            dotColors.take(3).forEach { color ->
                Box(
                    modifier = Modifier
                        .width(4.dp).height(4.dp)
                        .background(if (selected) foreground else color, shape = androidx.compose.foundation.shape.CircleShape)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(8.dp).height(8.dp)
                .background(color, shape = androidx.compose.foundation.shape.CircleShape)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

