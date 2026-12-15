// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.pulsetask.app.MainActivity
import com.pulsetask.app.OPEN_TODAY_EXTRA
import com.pulsetask.app.R
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.TaskDatabase
import com.pulsetask.app.data.daysRemaining
import com.pulsetask.app.data.effectiveDueAt
import com.pulsetask.app.data.isOneShotDone
import com.pulsetask.app.ui.theme.PulseTaskDark
import com.pulsetask.app.ui.theme.PulseTaskAmoled
import com.pulsetask.app.ui.theme.AppTheme
import com.pulsetask.app.ui.theme.PulseTaskLight
import com.pulsetask.app.ui.theme.ThemePreference
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class PulseTaskWidget : GlanceAppWidget() {

    /**
     * Les tâches et le thème sont lus EN DIRECT (Flow) dans `provideContent`, pas une seule fois
     * avant : Glance garde la « session » du widget ouverte ~45 s après chaque réveil, et une mise
     * à jour demandée pendant ce temps (`updateAll`) ne rappelle PAS `provideGlance`, elle ne fait
     * que recomposer. Avec des données lues une fois au début de la session, ce rafraîchissement
     * était perdu : deux « Fait » à quelques secondes d'intervalle → le widget montrait encore la
     * 2ᵉ tâche en retard, jusqu'au prochain rafraîchissement (minuit…).
     */
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = TaskDatabase.getInstance(context).taskDao()
        val initialTasks = dao.getAllTasksOnce()
        val initialTheme = ThemePreference.get(context)
        val systemIsDark = context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        provideContent {
            val all by remember { dao.getAllTasks() }.collectAsState(initialTasks)
            val theme by remember { ThemePreference.flow(context) }.collectAsState(initialTheme)

            val active = all.filter { !it.isDisabled && !it.isOneShotDone }
            val tasks = active
                .filter { !(it.recurrenceType == "ONE_SHOT" && it.targetDate == 0L) }
                .sortedBy { it.effectiveDueAt }
            val somedayTasks = active
                .filter { it.recurrenceType == "ONE_SHOT" && it.targetDate == 0L }
            val isDark = theme.isDark(systemIsDark)

            WidgetBody(tasks, somedayTasks, isDark, theme == AppTheme.AMOLED, context)
        }
    }
}

@DrawableRes
private fun iconResForKey(key: String): Int = when (key) {
    "moto"     -> R.drawable.ic_widget_moto
    "car"      -> R.drawable.ic_widget_car
    "bike"     -> R.drawable.ic_widget_bike
    "home"     -> R.drawable.ic_widget_home
    "security" -> R.drawable.ic_widget_security
    "health"   -> R.drawable.ic_widget_health
    "pets"     -> R.drawable.ic_widget_pets
    "garden"   -> R.drawable.ic_widget_garden
    "shopping" -> R.drawable.ic_widget_shopping
    "work"     -> R.drawable.ic_widget_work
    "sport"    -> R.drawable.ic_widget_sport
    "hobby"    -> R.drawable.ic_widget_hobby
    "tools"    -> R.drawable.ic_widget_tools
    "admin"    -> R.drawable.ic_widget_admin
    else       -> R.drawable.ic_widget_task
}

@Composable
private fun WidgetBody(
    tasks: List<Task>,
    somedayTasks: List<Task>,
    isDark: Boolean,
    isAmoled: Boolean,
    context: Context
) {
    val colors = when {
        isAmoled -> PulseTaskAmoled
        isDark -> PulseTaskDark
        else -> PulseTaskLight
    }
    val bgColor = colors.surfaceContainerLow
    val textColor = colors.onSurface
    val titleColor = colors.primary
    val subColor = colors.onSurfaceVariant
    val dividerColor = colors.outlineVariant

    val openAppAction = actionStartActivity<MainActivity>()
    val addAction = androidx.glance.appwidget.action.actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            putExtra("open_add", true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    )
    // Titre : ouvre la liste sur « Aujourd'hui » s'il y a des tâches en retard ou du jour,
    // comme la tuile (le reste du fond ouvre l'appli normalement).
    val openTodayAction = androidx.glance.appwidget.action.actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            putExtra(OPEN_TODAY_EXTRA, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(bgColor))
            .padding(12.dp)
            .clickable(openAppAction)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text  = context.getString(R.string.app_name),
                style = TextStyle(color = ColorProvider(titleColor), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight().clickable(openTodayAction)
            )
            Image(
                provider = ImageProvider(R.drawable.ic_widget_add),
                contentDescription = context.getString(R.string.fab_new_task),
                modifier = GlanceModifier.size(22.dp).clickable(addAction),
                colorFilter = ColorFilter.tint(ColorProvider(titleColor))
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(ColorProvider(dividerColor))) {}
        Spacer(modifier = GlanceModifier.height(6.dp))
        if (tasks.isEmpty() && somedayTasks.isEmpty()) {
            Text(
                text  = context.getString(R.string.widget_no_tasks),
                style = TextStyle(color = ColorProvider(subColor), fontSize = 15.sp)
            )
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(tasks, itemId = { it.id.toLong() }) { task ->
                    val openTaskAction = actionRunCallback<OpenTaskAction>(
                        actionParametersOf(OpenTaskAction.KEY_TASK_ID to task.id)
                    )
                    WidgetTaskRow(task, textColor, isDark, openTaskAction, context)
                }
                if (somedayTasks.isNotEmpty()) {
                    item {
                        Text(
                            text  = context.getString(R.string.section_someday),
                            style = TextStyle(color = ColorProvider(subColor), fontSize = 12.sp,
                                fontWeight = FontWeight.Bold),
                            modifier = GlanceModifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(somedayTasks, itemId = { it.id.toLong() }) { task ->
                        val openTaskAction = actionRunCallback<OpenTaskAction>(
                            actionParametersOf(OpenTaskAction.KEY_TASK_ID to task.id)
                        )
                        WidgetTaskRow(task, textColor, isDark, openTaskAction, context, isSomeday = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetTaskRow(
    task: Task,
    textColor: Color,
    isDark: Boolean,
    openApp: androidx.glance.action.Action,
    context: Context,
    isSomeday: Boolean = false
) {
    val subColor = if (isDark) Color(0xFFBBBBBB) else Color(0xFF555555)
    val label: String
    val labelColor: Color
    if (isSomeday) {
        label = context.getString(R.string.status_someday)
        labelColor = subColor
    } else {
        val days = task.daysRemaining
        val dueDateLabel: String = widgetDueDateLabel(task.effectiveDueAt)
        label = when {
            days < 0  -> context.getString(R.string.widget_overdue, dueDateLabel)
            days == 0 -> context.getString(R.string.widget_today, dueDateLabel)
            days == 1 -> context.getString(R.string.widget_tomorrow, dueDateLabel)
            else      -> context.resources.getQuantityString(R.plurals.widget_in_days, days, days, dueDateLabel)
        }
        // Aligné sur la palette de l'app (prune / bleu / ambre / vert) — variantes claires en thème sombre
        labelColor = when {
            days < 0  -> if (isDark) Color(0xFFB39DDB) else Color(0xFF7E57C2)  // retard — prune
            days == 0 -> if (isDark) Color(0xFF64B5F6) else Color(0xFF1E88E5)  // aujourd'hui — bleu
            days <= 3 -> if (isDark) Color(0xFFD8BD83) else Color(0xFF82683A)  // bientôt — ambre
            else      -> if (isDark) Color(0xFF81C784) else Color(0xFF43A047)  // à venir — vert
        }
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(openApp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(iconResForKey(task.iconKey)),
            contentDescription = null,
            modifier = GlanceModifier.size(16.dp),
            colorFilter = ColorFilter.tint(ColorProvider(textColor))
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = task.title,
                    style = TextStyle(color = ColorProvider(textColor), fontSize = 15.sp),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
                if (task.note.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_note),
                        contentDescription = null,
                        modifier = GlanceModifier.size(12.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(subColor))
                    )
                }
            }
            Text(text = label, style = TextStyle(color = ColorProvider(labelColor), fontSize = 13.sp))
        }
    }
}

/** Date d'échéance courte du widget (« 12 oct. », avec l'année si ce n'est pas l'année en cours).
 *  Hors composable : le widget Glance est entièrement redessiné à chaque mise à jour, la langue
 *  courante est donc relue à chaque fois (le contrôle lint NonObservableLocale vise Compose). */
private fun widgetDueDateLabel(millis: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    val today = Calendar.getInstance()
    val locale = Locale.ENGLISH
    val fmt = if (cal.get(Calendar.YEAR) == today.get(Calendar.YEAR))
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale,"d MMM"), locale)
    else
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale,"d MMM yyyy"), locale)
    return fmt.format(cal.time)
}
