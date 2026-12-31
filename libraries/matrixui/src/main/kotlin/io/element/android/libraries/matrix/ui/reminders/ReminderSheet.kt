/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.reminders

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.Reminder
import io.element.android.libraries.matrix.api.telemat.reminderPresets
import io.element.android.libraries.matrix.ui.scheduled.DateAndTimeItems
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt
import kotlinx.coroutines.launch

/** What a reminder says about itself, as "To answer" or "Reminder tomorrow at 09:00". */
fun Reminder.describe(context: Context, now: Long = System.currentTimeMillis()): String {
    val at = at ?: return "To answer"
    return (if (isDue(now)) "Reminded " else "Reminder ") + formatSendAt(context, at)
}

/** Picks when to be reminded of a message, or keeps it as "to answer" without a time. One tap does it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSheet(
    current: Reminder?,
    onPick: (at: Long?) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val presets = remember { reminderPresets(System.currentTimeMillis()) }
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = current?.takeIf { !it.isDue(System.currentTimeMillis()) }?.describe(context) ?: "Remind me",
            style = ElementTheme.typography.fontHeadingSmMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val own = picked
        if (own != null) {
            DateAndTimeItems(at = own, onChange = { picked = it })
            val valid = own > System.currentTimeMillis()
            Button(
                text = if (valid) "Remind me ${formatSendAt(own)}" else "Pick a time in the future",
                enabled = valid,
                onClick = { if (own > System.currentTimeMillis()) onPick(own) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
            return@ModalBottomSheet
        }
        presets.forEach { (label, time) ->
            ListItem(
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Time())),
                trailingContent = ListItemContent.Text(DateFormat.getTimeFormat(context).format(time)),
                onClick = { onPick(time) },
            ) { Text(label) }
        }
        ListItem(
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Calendar())),
            onClick = { picked = current?.at?.takeIf { it > System.currentTimeMillis() } ?: presets.last().second },
        ) { Text("Pick a time…") }
        if (current == null || current.at != null) {
            ListItem(
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Reply())),
                supportingContent = { Text("Kept under Unanswered") },
                onClick = { onPick(null) },
            ) { Text("No time, just to answer") }
        }
        if (current != null) {
            ListItem(
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Delete())),
                style = ListItemStyle.Destructive,
                onClick = onRemove,
            ) { Text("Remove the reminder") }
        }
    }
}

/** Changes reminders, saying what was done, with a way back. */
class ReminderActions(
    private val client: MatrixClient,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val context: Context,
) {
    private val reminders = client.telemat.reminders

    fun set(roomId: RoomId, eventId: EventId, at: Long?) {
        val done = if (at == null) "Kept as to answer" else "You'll be reminded ${formatSendAt(context, at)}"
        change(eventId, done) { reminders.set(roomId, eventId, at) }
    }

    fun remove(eventId: EventId, done: String = "Reminder removed") = change(eventId, done) { reminders.remove(eventId) }

    private fun change(eventId: EventId, done: String, change: suspend () -> Result<Unit>) {
        // Not the screen's scope: the change goes on when it's left.
        val scope = client.sessionCoroutineScope
        scope.launch {
            val before = reminders.load().of(eventId)
            change()
                .onSuccess {
                    snackbarDispatcher.post(
                        SnackbarMessage(done) {
                            scope.launch { if (before == null) reminders.remove(eventId) else reminders.restore(before) }
                        }
                    )
                }
                .onFailure { snackbarDispatcher.post(SnackbarMessage("That didn't work. Are you online?")) }
        }
    }
}
