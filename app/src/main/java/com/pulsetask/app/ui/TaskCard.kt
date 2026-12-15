// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PhonelinkRing
import androidx.compose.material.icons.outlined.Snooze
import com.pulsetask.app.data.Delivery
import com.pulsetask.app.notification.ReminderPlan
import com.pulsetask.app.notification.NotificationPreference
import com.pulsetask.app.data.EarlyOffset
import com.pulsetask.app.data.fits
import com.pulsetask.app.data.minimumGap
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.graphics.graphicsLayer
import com.pulsetask.app.R
import com.pulsetask.app.data.Task
import com.pulsetask.app.data.daysRemaining
import com.pulsetask.app.data.isOneShotDone
import com.pulsetask.app.data.recurrenceLabel
import com.pulsetask.app.data.statusLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// ── Swipe wrapper ────────────────────────────────────────────────────────────

private const val CARD_FADE_MS = 700
private const val CARD_MOVE_MS = 280
private const val CARD_RELEASE_ALPHA = 0.15f    // les voisines partent juste avant la fin du fondu
private const val CARD_BACK_MS = 250

/**
 * Disparition progressive des cartes. La carte s'efface sur place ([CARD_FADE_MS], à vitesse
 * constante). Juste avant la fin du fondu, la liste se réorganise (les voisines glissent,
 * [CARD_MOVE_MS]), pour ne pas laisser de trou vide ; puis la carte réapparaît à sa nouvelle place.
 * [finish] rend la vraie version de la tâche à la liste. Une tâche annulée pendant le fondu
 * disparaît de `leaving` : sa carte revient aussitôt.
 */
@Stable
internal class CardFades(private val scope: CoroutineScope, private val finish: (Int) -> Unit) {
    private val alphas = mutableStateMapOf<Int, Animatable<Float, AnimationVector1D>>()
    private val jobs = HashMap<Int, Job>()
    private val moving = HashSet<Int>()

    fun alpha(id: Int): Float = alphas[id]?.value ?: 1f

    fun sync(leaving: Set<Int>) {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            leaving.forEach(finish)
            return
        }
        leaving.filter { it !in jobs }.forEach { start(it) }
        jobs.keys.filter { it !in leaving && it !in moving }.forEach { id ->
            jobs.remove(id)?.cancel()
            alphas.remove(id)
        }
    }

    private fun start(id: Int) {
        val alpha = Animatable(1f)
        alphas[id] = alpha
        jobs[id] = scope.launch {
            val fadeOut = launch { alpha.animateTo(0f, tween(CARD_FADE_MS, easing = LinearEasing)) }
            snapshotFlow { alpha.value }.first { it <= CARD_RELEASE_ALPHA }
            moving += id
            finish(id)
            delay(CARD_MOVE_MS.toLong())
            fadeOut.join()
            alpha.animateTo(1f, tween(CARD_BACK_MS))
            alphas.remove(id)
            jobs.remove(id)
            moving -= id
        }
    }
}

/** Élément de liste qui glisse quand la liste se réorganise (sans fondu : les cartes ont le leur). */
@Composable
internal fun LazyItemScope.MovingListItem(content: @Composable () -> Unit) {
    Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = tween(CARD_MOVE_MS))) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableTaskCard(
    task: Task,
    onMarkDone: () -> Unit,
    onEdit: () -> Unit,
    onSnoozeDialog: (() -> Unit)?,
    doneToday: Boolean = false,
    hasChecklist: Boolean = false,
    highlighted: Boolean = false,
    onEditIcon: (() -> Unit)? = null,
    fade: () -> Float = { 1f },
    leavingDone: Boolean = false,
    onReminder: (() -> Unit)? = null
) {
    // Déjà faite aujourd'hui → on bloque « marquer fait » (swipe + ✓) jusqu'à demain.
    val canSwipeRight = !task.isOneShotDone && !doneToday
    // Swipe gauche → ouvre le dialog de report. Réservé aux tâches imminentes (échéance ≤ demain) :
    // geste rapide pour ce qui arrive bientôt. Pour reporter une tâche lointaine → icône réveil.
    val canSwipeLeft  = onSnoozeDialog != null && !task.isOneShotDone &&
        com.pulsetask.app.data.TaskRules.canSnooze(task) && task.daysRemaining <= 1

    // A settled gesture fires once. Do not replay a dismissal after recreation.
    val state = remember(task.id) {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { distance -> distance * 0.4f }
    }
    LaunchedEffect(state, state.settledValue) {
        when (state.settledValue) {
            SwipeToDismissBoxValue.StartToEnd -> if (canSwipeRight) onMarkDone()
            SwipeToDismissBoxValue.EndToStart -> if (canSwipeLeft) onSnoozeDialog.invoke()
            SwipeToDismissBoxValue.Settled -> return@LaunchedEffect
        }
        state.reset()
    }

    SwipeToDismissBox(
        state                       = state,
        enableDismissFromStartToEnd = canSwipeRight,
        enableDismissFromEndToStart = canSwipeLeft,
        backgroundContent = { SwipeBackground(state.targetValue) }
    ) {
        TaskCard(task, onMarkDone, onEdit, doneToday, hasChecklist = hasChecklist,
            highlighted = highlighted, onEditIcon = onEditIcon, fade = fade, leavingDone = leavingDone, onReminder = onReminder)
    }
}

@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val isRight = direction == SwipeToDismissBoxValue.StartToEnd
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .clip(CardDefaults.shape)
            .background(if (isRight) Color(0xFF246B43) else Color(0xFF75581D)),
        contentAlignment = if (isRight) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        Icon(
            imageVector = if (isRight) Icons.Filled.CheckCircle else Icons.Filled.Alarm,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun taskStatusColor(task: Task): Color {
    val colors = MaterialTheme.colorScheme
    if (task.isDisabled || task.recurrenceType == "ONE_SHOT" && task.targetDate == 0L)
        return colors.onSurfaceVariant
    val dark = colors.surface.luminance() < 0.5f
    val green = if (dark) Color(0xFF81C784) else Color(0xFF246B43)
    if (task.isOneShotDone) return green
    val days = task.daysRemaining
    return when {
        days < 0 -> colors.error
        days == 0 -> colors.primary
        days <= 3 -> colors.tertiary
        else -> green
    }
}

@Composable
fun TaskCard(
    task: Task,
    onMarkDone: () -> Unit,
    onEdit: () -> Unit,
    doneToday: Boolean = false,
    onRestore: (() -> Unit)? = null,
    hasChecklist: Boolean = false,
    // Carte qu'on vient de créer ou de modifier : fond dans la couleur douce du thème, qui s'estompe.
    highlighted: Boolean = false,
    // Toucher le picto de catégorie : raccourci vers le formulaire (le reste de la carte ouvre la
    // page d'actions). null = picto simple, non cliquable.
    onEditIcon: (() -> Unit)? = null,
    // Disparition progressive après « Fait », « Reporter » ou « Passer » (cf. CardFades).
    fade: () -> Float = { 1f },
    leavingDone: Boolean = false,
    onReminder: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val glow = remember { Animatable(0f) }
    val completion = remember { Animatable(0f) }
    LaunchedEffect(leavingDone) {
        if (leavingDone && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            completion.animateTo(1f, tween(90))
            completion.animateTo(0f, tween(310))
        } else completion.snapTo(0f)
    }
    LaunchedEffect(highlighted) {
        if (highlighted) {
            glow.snapTo(1f)
            delay(400)
            glow.animateTo(0f, tween(durationMillis = 1_600))
        } else glow.snapTo(0f)
    }
    val baseColor = MaterialTheme.colorScheme.surfaceContainerLow
    // Couleur de mise en évidence : la carte teintée à 30 % de la couleur principale du thème.
    // (primaryContainer était plus SOMBRE que la carte en thème sombre — invisible en Nuit
    // électrique ; la couleur principale ressort dans les thèmes clairs comme sombres.)
    val highlightColor = lerp(baseColor, MaterialTheme.colorScheme.primary, 0.3f)

    val statusColor = taskStatusColor(task)
    val scheduled = !task.isOneShotDone && (task.recurrenceType != "ONE_SHOT" || task.targetDate > 0L)
    val mode = if (ReminderPlan.hasReminders(task)) task.options.delivery else Delivery.NONE
    val advance = if (mode == Delivery.NONE) "" else task.notifyAdvance.ifEmpty { NotificationPreference.getAdvance(context) }
    val early = remember(advance, mode) { if (mode == Delivery.NONE) emptyList() else EarlyOffset.parse(advance) }
    val earlySummary = remember(early, task.recurrenceType, task.intervalDays, task.weekDays, task.monthDays) {
        if (early.isEmpty()) "" else {
            val gap = task.minimumGap()
            early.joinToString(" · ") {
                when {
                    !it.fits(gap) -> "Review " + it.compact + " reminder"
                    early.size == 1 && it.label.length <= 18 -> it.label + " early"
                    else -> it.compact + " early"
                }
            }
        }
    }
    val subtitle = task.statusLabel(context) + if (scheduled) {
        val hour = task.notifyHour.takeIf { it in 0..23 } ?: NotificationPreference.getHour(context)
        val clock = timeLabel(hour, task.options.dueMinute, android.text.format.DateFormat.is24HourFormat(context))
        " · $clock"
    } else ""
    val recLabel = remember(task, context) { task.recurrenceLabel(context) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .graphicsLayer { alpha = fade() }
            .clickable(onClick = onEdit),
        colors = CardDefaults.cardColors(
            containerColor = lerp(lerp(baseColor, highlightColor, glow.value),
                com.pulsetask.app.ui.theme.ChampagneGold, completion.value * 0.26f)
        ),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 76.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            if (onEditIcon != null) {
                // Zone tactile de 48 dp (IconButton), aux mêmes positions que le picto seul :
                // 4 + 48 + 4 = 14 + 28 + 14.
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(onClick = onEditIcon) {
                    Icon(
                        imageVector = taskIcon(task.iconKey), contentDescription = stringResource(R.string.action_edit),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                            .padding(8.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            } else {
                Spacer(modifier = Modifier.width(14.dp))
                Icon(
                    imageVector = taskIcon(task.iconKey), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                            .padding(8.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
            }
            // Marge verticale de 8 dp : une carte normale (titre sur 1 ligne + 2 lignes) garde ses
            // 72 dp (56 dp de texte + 2 × 8), une carte plus remplie grandit SANS que le texte touche
            // les bords haut et bas (avant : aucune marge). Titre limité à 2 lignes (« … » au-delà),
            // il reste complet dans le formulaire et la page d'actions.
            Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(text = task.title, style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).background(statusColor, CircleShape))
                    Text(text = subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (recLabel != null) {
                    Text(text = recLabel, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (early.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.MoreTime, "Early reminder", Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.tertiary)
                        Text(earlySummary,
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
                if (task.note.isNotBlank() || (!task.isOneShotDone && (hasChecklist || task.attachmentFileName != null))) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (task.note.isNotBlank()) {
                        NotePreview(task.id, task.title, task.note)
                    }
                    if (!task.isOneShotDone && hasChecklist) {
                        Icon(Icons.Filled.Checklist, contentDescription = stringResource(R.string.cd_checklist),
                            tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                    }
                    if (!task.isOneShotDone && task.attachmentFileName != null) {
                        Icon(Icons.Filled.AttachFile, contentDescription = stringResource(R.string.cd_attachment),
                            tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                    }
                }
            }
            if (scheduled && !task.isDisabled) {
                val image = when (mode) {
                    Delivery.SILENT -> Icons.Outlined.NotificationsOff
                    Delivery.NOTIFICATION -> Icons.Outlined.Notifications
                    Delivery.ALARM -> Icons.Outlined.Alarm
                    Delivery.FULL_SCREEN -> Icons.Outlined.PhonelinkRing
                    Delivery.NONE -> Icons.Outlined.NotificationsNone
                }
                IconButton(onClick = onReminder ?: onEditIcon ?: onEdit) {
                    Icon(image, if (mode == Delivery.NONE) "Set reminder" else mode.label,
                        Modifier.size(26.dp), tint = if (mode == Delivery.NONE) MaterialTheme.colorScheme.outline
                        else MaterialTheme.colorScheme.primary)
                }
            }
            if (!task.isOneShotDone && !task.isDisabled) {
                IconButton(onClick = onMarkDone, enabled = !doneToday) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = stringResource(R.string.cd_mark_done),
                        tint = when {
                            leavingDone -> MaterialTheme.colorScheme.tertiary
                            doneToday   -> MaterialTheme.colorScheme.outline
                            else        -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(32.dp))
                }
            } else if (onRestore != null) {
                IconButton(onClick = onRestore) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.cd_restore_task),
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}
