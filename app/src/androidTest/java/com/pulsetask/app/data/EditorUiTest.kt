// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.pulsetask.app.ui.*
import com.pulsetask.app.ui.theme.AppTheme
import com.pulsetask.app.ui.theme.PulseTaskTheme
import org.junit.Rule
import org.junit.Test

class EditorUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun completionChoicesUseOneDelay() {
        compose.setContent {
            PulseTaskTheme(AppTheme.DARK) {
                var days by remember { mutableIntStateOf(-1) }
                Column(Modifier.width(300.dp)) { CompletionEditor(days, false) { delay, _ -> days = delay } }
            }
        }
        compose.onNodeWithText("Keep").assertIsSelected().performClick()
        compose.onNodeWithText("Custom").assertDoesNotExist()
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("10")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Archive after 10 days").assertIsDisplayed()
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("Immediately").performClick()
        compose.onNodeWithText("Archive immediately").assertIsDisplayed()
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Keep on the main list indefinitely").assertIsDisplayed()
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("0")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Keep").assertIsSelected()
    }

    @Test fun noteKeepsDraftAcrossExpansion() {
        compose.setContent {
            PulseTaskTheme(AppTheme.LIGHT) {
                var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("Draft")) }
                TaskNote(field) { field = it }
            }
        }
        compose.onNodeWithContentDescription("Expand note").performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Updated note")
        compose.onNodeWithContentDescription("Collapse note").performClick()
        compose.onNodeWithText("Updated note").assertIsDisplayed()
    }

    @Test fun customIntervalDoesNotCommitUntilSaved() {
        var days = 1
        compose.setContent {
            PulseTaskTheme(AppTheme.LIGHT) {
                IntervalDialog("Overdue reminders", days, listOf("Off" to 0, "Every day" to 1),
                    "Count from the due date.", {}) { days = it }
            }
        }
        compose.onNodeWithText("Custom").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("۶")
        compose.onNodeWithText("Back").performClick()
        compose.runOnIdle { check(days == 1) }
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { check(days == 6) }
    }

    @Test fun clockAndEarlyReminderDialogs() {
        compose.setContent {
            PulseTaskTheme(AppTheme.LIGHT) {
                var options by remember { mutableStateOf(TaskOptions()) }
                var early by remember { mutableStateOf("J0") }
                Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
                    ReminderEditor(0, early, options, { _, _ -> }, { early = it }, { options = it })
                }
            }
        }
        compose.onNodeWithText("Task time").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Clock").performClick()
        compose.onNodeWithText("Keyboard").assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Early reminders").performClick()
        compose.onNode(hasSetTextAction() and hasText("Minutes")).performTextInput("30")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("30 minutes before").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove 30 minutes").performClick()
        compose.onNodeWithText("30 minutes before").assertDoesNotExist()
        compose.onNodeWithText("Reminder").performClick()
        compose.onNodeWithText("No reminder").performClick()
        compose.onNodeWithText("Early reminders").assertDoesNotExist()
    }

    @Test fun longTitleAndDeliveryIcons() {
        val mode = mutableStateOf(Delivery.NONE)
        compose.setContent {
            PulseTaskTheme(AppTheme.AMOLED) {
                Column(Modifier.width(280.dp)) {
                    TaskCard(Task(title = "A long task ".repeat(18), intervalDays = 1, lastDoneAt = 0,
                        iconKey = "home", options = TaskOptions(delivery = mode.value)),
                        onMarkDone = {}, onEdit = {}, hasChecklist = true)
                }
            }
        }
        Delivery.entries.forEach { delivery ->
            compose.runOnIdle { mode.value = delivery }
            val icon = compose.onNodeWithContentDescription(delivery.label, useUnmergedTree = true)
            if (delivery == Delivery.NONE) icon.assertDoesNotExist() else icon.assertIsDisplayed()
        }
    }
}
