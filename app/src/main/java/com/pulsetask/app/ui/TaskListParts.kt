// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R

// ── Liste vide (aucune tâche) ────────────────────────────────────────────────

@Composable
internal fun EmptyTaskList() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                Icons.Filled.CheckCircle, contentDescription = null,
                modifier = Modifier.size(52.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(stringResource(R.string.empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
        }
    }
}

// ── Bandeau rappel de sauvegarde ─────────────────────────────────────────────

@Composable
internal fun BackupReminderBanner(onClick: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        color    = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clickable(onClick = onClick)
    ) {
        Row(
            modifier          = Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.Backup, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.backup_banner_message),
                style    = MaterialTheme.typography.bodyMedium,
                color    = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.backup_banner_dismiss),
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

// ── Bandeau permission notifications ─────────────────────────────────────────

@Composable
internal fun NotifPermissionBanner(onClick: () -> Unit) {
    Surface(
        color    = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clickable(onClick = onClick)
    ) {
        Row(
            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.NotificationsActive, contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.notif_banner_message),
                style    = MaterialTheme.typography.bodyMedium,
                color    = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.notif_banner_action),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

// ── Filtre catégories (chips scrollables + fondu) ────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryFilterRow(
    usedCategories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    todayCount: Int?,              // null = pas de puce « Aujourd'hui »
    todaySelected: Boolean,
    onSelectToday: () -> Unit
) {
    val rowState = rememberLazyListState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // « Toutes » — épinglé à gauche, ne scrolle jamais
        Spacer(Modifier.width(12.dp))
        FilterChip(
            selected = selected == null && !todaySelected,
            onClick  = { onSelect(null) },
            label    = { Text(stringResource(R.string.filter_all)) }
        )
        Spacer(Modifier.width(8.dp))
        // « Aujourd'hui · N » — épinglé aussi, juste après « Toutes »
        if (todayCount != null) {
            FilterChip(
                selected = todaySelected,
                onClick  = onSelectToday,
                label    = { Text(stringResource(R.string.filter_today, todayCount)) }
            )
            Spacer(Modifier.width(8.dp))
        }

        // Catégories — scrollables, avec fondu bord-conscient
        LazyRow(
            state    = rowState,
            modifier = Modifier
                .weight(1f)
                .horizontalFadingEdges(rowState),
            contentPadding        = PaddingValues(end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(usedCategories, key = { it }) { key ->
                val option = taskIconOptions.first { it.key == key }
                FilterChip(
                    selected = selected == key,
                    onClick  = { onSelect(key) },
                    label    = { Text(stringResource(option.labelResId)) },
                    leadingIcon = {
                        Icon(option.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            }
        }
    }
}

// ── Filtre « Aujourd'hui » : tout est fait ───────────────────────────────────

@Composable
internal fun TodayAllDone(nextTask: String?, onShowAll: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp)
    ) {
            Icon(
                Icons.Filled.CheckCircle, contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = Color(0xFF1E88E5)   // le bleu « aujourd'hui » des cartes
            )
        Text(stringResource(R.string.today_all_done),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center)
        if (nextTask != null) {
            Text(nextTask,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(4.dp))
        FilledTonalButton(onClick = onShowAll) {
            Text(stringResource(R.string.today_show_all))
        }
    }
}

// ── Composables partagés ─────────────────────────────────────────────────────

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text     = text.uppercase(),
        style    = MaterialTheme.typography.labelSmall,
        color    = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    )
}
