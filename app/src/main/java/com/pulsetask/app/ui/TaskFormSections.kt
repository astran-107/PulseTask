// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R

/*
 * Sections du formulaire de tâche (TaskFormScreen). Purement visuelles : l'état et les règles
 * restent dans TaskFormContent, qui passe les valeurs et ce qu'il faut faire à chaque geste.
 * Chaque section émet son libellé puis ses contrôles directement dans la colonne du formulaire
 * (pas de conteneur à elle) : l'espacement entre les éléments reste celui du formulaire.
 */

// ── Pièce jointe (photo) ──────────────────────────────────────────────────────

@Composable
internal fun AttachmentPreview(
    fileName: String?,
    processing: Boolean,
    onRemove: () -> Unit
) {
    if (fileName != null || processing) Text(stringResource(R.string.form_attachment_label), style = MaterialTheme.typography.labelMedium)
    if (fileName != null) {
        // Photo puis bouton « Retirer la photo » dessous, aligné à droite : ne recouvre jamais la
        // photo, quel que soit son format (avant : icône poubelle posée sur la photo, qui
        // masquait un coin des photos en paysage).
        Column(modifier = Modifier.fillMaxWidth()) {
            AttachmentPhoto(fileName = fileName, maxHeight = 240.dp)
            TextButton(
                onClick = onRemove,
                modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.form_attachment_remove))
            }
        }
    } else if (processing) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(32.dp))
        }
    }
}

// ── Récurrence ────────────────────────────────────────────────────────────────

/** Type de récurrence (Unique / Jours / Hebdo / Mensuel), puis le réglage propre au type, puis
 *  le récapitulatif [preview] (« Tous les lundis et jeudis »…). */
@Composable
internal fun RecurrencePicker(
    recurrenceType: String,
    onRule: (String, String, Int, Int) -> Unit,
    intervalText: String,
    weekDayOptions: List<Pair<String, Int>>,
    weekDays: Int,
    monthDays: Int,
    oneShotHasDate: Boolean,
    targetDate: Long,
    todayMillis: Long,
    tomorrowMillis: Long,
    onPickToday: () -> Unit,
    onPickFixedDate: () -> Unit,
    onPickSomeday: () -> Unit,
    onCalculate: (java.time.ZonedDateTime) -> Unit,
    preview: String
) {
    val recurrenceOptions = listOf(
        "ONE_SHOT" to R.string.form_recurrence_oneshot,
        "DAYS"     to R.string.form_recurrence_days,
        "WEEKLY"   to R.string.form_recurrence_weekly,
        "MONTHLY"  to R.string.form_recurrence_monthly,
        "YEARLY"   to R.string.form_recurrence_yearly
    )
    var open by rememberSaveable { mutableStateOf(false) }
    var dateOpen by rememberSaveable { mutableStateOf(false) }
    var calculate by rememberSaveable { mutableStateOf(false) }
    val current = recurrenceOptions.find { it.first == recurrenceType } ?: recurrenceOptions.first()
    PreferenceLink(stringResource(R.string.form_recurrence_label),
        if (recurrenceType == "ONE_SHOT" || preview.isBlank()) stringResource(current.second) else preview, Icons.Filled.Repeat) {
        open = true
    }
    if (recurrenceType == "ONE_SHOT") {
        val date = when {
            !oneShotHasDate -> stringResource(R.string.form_oneshot_someday)
            targetDate == todayMillis -> "Today · " + formatDate(targetDate)
            targetDate == tomorrowMillis -> "Tomorrow · " + formatDate(targetDate)
            else -> formatDate(targetDate)
        }
        PreferenceLink(stringResource(R.string.form_due_date_label), date, Icons.Filled.DateRange) { dateOpen = true }
        if (dateOpen) SettingsChoices(R.string.form_due_date_label,
            listOf("Today · " + formatDate(todayMillis), "Pick a date", "Calculate from a start time", "No date"),
            when {
                !oneShotHasDate -> 3
                targetDate == todayMillis -> 0
                else -> 1
            }, onDismiss = { dateOpen = false }) {
            dateOpen = false
            when (it) {
                0 -> onPickToday()
                1 -> onPickFixedDate()
                2 -> calculate = true
                else -> onPickSomeday()
            }
        }
        if (calculate) RelativeDateDialog({ calculate = false }) {
            onCalculate(it)
            calculate = false
        }
    }
    if (!open) return
    var stage by rememberSaveable { mutableStateOf("") }
    var interval by rememberSaveable { mutableStateOf(intervalText) }
    var week by rememberSaveable { mutableIntStateOf(weekDays) }
    var month by rememberSaveable { mutableIntStateOf(monthDays) }
    fun applyRule(key: String) {
        onRule(key, if (key == "DAYS") interval else "",
            if (key == "WEEKLY") week else 0, if (key == "MONTHLY") month else 0)
        open = false
    }
    fun back() { if (stage.isEmpty()) open = false else stage = "" }
    val valid = when (stage) {
        "DAYS" -> (interval.toIntOrNull() ?: 0) > 0
        "WEEKLY" -> week != 0
        "MONTHLY" -> month != 0
        else -> false
    }
    AlertDialog(onDismissRequest = ::back, title = {
        Text(stringResource(recurrenceOptions.find { it.first == stage }?.second ?: R.string.form_recurrence_label))
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (stage) {
                "" -> recurrenceOptions.forEach { (key, label) ->
                    FilterChip(selected = key == recurrenceType, modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (key == "DAYS") "Custom interval" else stringResource(label)) },
                        onClick = {
                            if (key == "ONE_SHOT" || key == "YEARLY") applyRule(key) else stage = key
                        })
                }
                "DAYS" -> OutlinedTextField(interval, {
                    if (it.length <= 4 && it.all(Char::isDigit)) interval = it
                }, label = { Text("Repeat every") }, suffix = { Text("days") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                "WEEKLY" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    weekDayOptions.forEach { (label, day) ->
                        val bit = 1 shl day
                        FilterChip(selected = (week and bit) != 0, onClick = { week = week xor bit },
                            label = { Text(label) })
                    }
                }
                "MONTHLY" -> MonthDayGrid(selected = month, onToggle = { month = month xor it })
            }
        }
    }, confirmButton = {
        if (stage.isEmpty()) TextButton(onClick = ::back) { Text("Cancel") }
        else TextButton(enabled = valid, onClick = { applyRule(stage) }) { Text("Apply") }
    }, dismissButton = {
        if (stage.isNotEmpty()) TextButton(onClick = ::back) { Text("Back") }
    })
}

/** Récapitulatif de la récurrence en cours de saisie (« Tous les 3 jours », « Chaque lundi et
 *  jeudi », « Le 1er et le 15 de chaque mois », « Un jour »…) ; vide tant qu'elle est incomplète. */
internal fun recurrencePreviewText(
    resources: Resources,
    recAnd: String,
    recurrenceType: String,
    intervalText: String,
    weekDayOptions: List<Pair<String, Int>>,
    weekDays: Int,
    monthDays: Int,
    oneShotHasDate: Boolean,
    targetDate: Long
): String = when (recurrenceType) {
    "YEARLY" -> resources.getString(R.string.rec_yearly)
    "DAYS" -> {
        val n = intervalText.toIntOrNull()
        when {
            n == null || n <= 0 -> ""
            n == 1 -> resources.getString(R.string.rec_every_day)
            else   -> resources.getQuantityString(R.plurals.rec_every_n_days, n, n)
        }
    }
    "WEEKLY" -> {
        if (weekDays == 0) ""
        else {
            val names = weekDayOptions
                .filter { (_, cal) -> (weekDays shr cal) and 1 == 1 }
                .map { (name, _) -> name }
            val dayStr = when (names.size) {
                0    -> ""
                1    -> names[0]
                else -> names.dropLast(1).joinToString(", ") + " $recAnd ${names.last()}"
            }
            resources.getString(R.string.rec_preview_weekly, dayStr)
        }
    }
    "MONTHLY" -> {
        if (monthDays == 0) ""
        else {
            val parts = mutableListOf<String>()
            for (d in 1..31) {
                if ((monthDays shr d) and 1 == 1)
                    parts.add(if (d == 1) {
                        resources.getString(R.string.month_first_ordinal)
                    } else {
                        resources.getString(R.string.month_day_format, d)
                    })
            }
            if (monthDays and 1 == 1) parts.add(resources.getString(R.string.month_last_day_short))
            val partStr = when (parts.size) {
                0    -> ""
                1    -> parts[0]
                else -> parts.dropLast(1).joinToString(", ") + " $recAnd ${parts.last()}"
            }
            resources.getString(R.string.rec_preview_monthly, partStr)
        }
    }
    "ONE_SHOT" -> when {
        !oneShotHasDate -> resources.getString(R.string.rec_preview_someday)
        targetDate > 0L -> resources.getString(R.string.rec_preview_oneshot_date, formatDate(targetDate))
        else            -> ""
    }
    else -> ""
}

// ── Icône ─────────────────────────────────────────────────────────────────────

/** Grille des catégories : autant de colonnes (5 au plus) que la largeur et le libellé le plus
 *  long le permettent (police agrandie, langues aux mots longs). Au-dessus, la rangée
 *  « Fréquentes » ([frequentKeys], cf. FrequentIcons) reprend en raccourci les catégories les plus
 *  choisies, sur les dernières colonnes : la grille, elle, ne bouge jamais. */
@Composable
internal fun IconPicker(
    selectedKey: String,
    modifier: Modifier = Modifier,
    frequentKeys: List<String> = emptyList(),
    onSelect: (String) -> Unit
) {
    Text(stringResource(R.string.form_icon_label), style = MaterialTheme.typography.labelMedium)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelSmall

        val maxTextWidth = taskIconOptions.maxOf { option ->
            measurer.measure(stringResource(option.labelResId), style).size.width
        }

        val itemWidth = with(LocalDensity.current) {
            (maxTextWidth.toDp() + 24.dp).coerceAtLeast(80.dp)
        }

        val columns = (maxWidth / itemWidth).toInt().coerceIn(1, 4)
        val frequent = frequentKeys.mapNotNull { key -> taskIconOptions.find { it.key == key } }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (frequent.isNotEmpty() && columns >= frequent.size) {
                Text(stringResource(R.string.form_icon_frequent), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    frequent.forEach { option ->
                        IconCell(option, option.key == selectedKey, true, { onSelect(option.key) }, Modifier.weight(1f))
                    }
                    repeat(columns - frequent.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = columns
            ) {
                taskIconOptions.forEach { option ->
                    IconCell(option, isSelected = option.key == selectedKey, framed = false,
                        onClick = { onSelect(option.key) }, modifier = Modifier.weight(1f))
                }
                // Dernière rangée incomplète (à 4 colonnes : 4 + 4 + 4 + 3) : des cases vides la complètent,
                // pour que ses icônes gardent la largeur des autres et restent alignées sous les colonnes
                // du dessus au lieu de s'étirer. Sans hauteur, inertes, ignorées par TalkBack.
                val remainder = taskIconOptions.size % columns
                if (remainder != 0) repeat(columns - remainder) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Une case de catégorie (icône + libellé). [framed] : raccourci de la rangée « Fréquentes », encadré. */
@Composable
private fun IconCell(option: TaskIconOption, isSelected: Boolean, framed: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val label = stringResource(option.labelResId)
    val shape = RoundedCornerShape(8.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(shape)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else Color.Transparent
            )
            .then(if (framed) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = option.icon,
            contentDescription = label,
            tint = if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis,
            color = if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ── Actions sur tâche existante ───────────────────────────────────────────────

/** Supprimer, mettre en pause / reprendre, dupliquer, historique (récurrentes seulement). */
@Composable
internal fun TaskFormActions(
    isDisabled: Boolean,
    showHistory: Boolean,
    onDelete: () -> Unit,
    onTogglePause: () -> Unit,
    onDuplicate: () -> Unit,
    onShowHistory: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = stringResource(R.string.cd_delete),
                tint = MaterialTheme.colorScheme.error
            )
        }
        IconButton(onClick = onTogglePause) {
            Icon(
                imageVector = if (isDisabled) Icons.Filled.PlayCircle
                              else Icons.Filled.PauseCircle,
                contentDescription = stringResource(
                    if (isDisabled) R.string.cd_resume else R.string.cd_pause
                ),
                tint = if (isDisabled) Color(0xFF9C8552)
                       else MaterialTheme.colorScheme.outline
            )
        }
        IconButton(onClick = onDuplicate) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.cd_duplicate),
                tint = MaterialTheme.colorScheme.outline
            )
        }
        if (showHistory) {
            IconButton(onClick = onShowHistory) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = stringResource(R.string.cd_history),
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}
