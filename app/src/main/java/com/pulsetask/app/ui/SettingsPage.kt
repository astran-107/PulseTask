// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pulsetask.app.R

internal enum class SettingsPage(@get:StringRes val title: Int, @get:StringRes val summary: Int, val icon: ImageVector) {
    LOCK_SCREEN(R.string.settings_page_lock, R.string.settings_summary_lock, Icons.Outlined.Alarm),
    PERMISSIONS(R.string.settings_page_permissions, R.string.settings_summary_permissions, Icons.Outlined.Security),
    BACKUP(R.string.settings_page_backup, R.string.settings_summary_backup, Icons.Outlined.Backup),
}

@Composable
internal fun SettingsChoices(
    @StringRes title: Int,
    options: List<String>,
    selected: Int = -1,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp).selectableGroup(),
                state = rememberLazyListState((selected - 2).coerceAtLeast(0))) {
                itemsIndexed(options) { index, label ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .selectable(index == selected, role = Role.RadioButton, onClick = { onSelect(index) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = index == selected, onClick = null, modifier = Modifier.padding(end = 14.dp))
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}
