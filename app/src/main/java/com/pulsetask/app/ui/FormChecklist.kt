// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R

/** Article de checklist en cours d'édition dans le formulaire. `key` est stable (identité
 *  Compose + focus), indépendant de la position dans la liste. */
internal data class FormChecklistItem(val key: Int, val label: String, val isChecked: Boolean)

/** Sauvegarde de la liste en cours d'édition : (clé, libellé, coché) à plat, types que le Bundle accepte. */
internal val ChecklistSaver: Saver<List<FormChecklistItem>, Any> = listSaver(
    save = { items -> items.flatMap { listOf(it.key, it.label, it.isChecked) } },
    restore = { flat -> flat.chunked(3).map { (k, l, c) -> FormChecklistItem(k as Int, l as String, c as Boolean) } }
)

@Composable
internal fun ChecklistItemRow(
    item: FormChecklistItem,
    requestFocus: Boolean,
    onFocusHandled: () -> Unit,
    onLabelChange: (String) -> Unit,
    onNext: () -> Unit,
    onRemove: () -> Unit,
    showMoveButtons: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
            onFocusHandled()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = item.label,
            onValueChange = onLabelChange,
            placeholder = { Text(stringResource(R.string.form_checklist_item_hint)) },
            // Pas singleLine : un champ sur une seule ligne défile horizontalement (illisible pour
            // un article un peu long) et peut filtrer les retours à la ligne d'un texte collé.
            // « Suivant » explicite empêche l'IME d'insérer un retour à la ligne à la saisie.
            maxLines = 4,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            modifier = Modifier.weight(1f).focusRequester(focusRequester)
        )
        // Croix à GAUCHE des flèches, avec un espace : la suppression (destructive) est éloignée
        // du bord droit où le pouce vise les flèches, fréquemment utilisées.
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.cd_remove_checklist_item),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        if (showMoveButtons) {
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.cd_move_up),
                    modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.cd_move_down),
                    modifier = Modifier.size(30.dp))
            }
        }
    }
}
