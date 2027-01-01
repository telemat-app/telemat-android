/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.scheduled

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.snackbar.LocalSnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.scheduled.ScheduledFile
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.telemat.Reminder
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.api.telemat.messageExcerpt
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.reminders.ReminderActions
import io.element.android.libraries.matrix.ui.reminders.ReminderSheet
import io.element.android.libraries.matrix.ui.scheduled.EditScheduledMessageDialog
import io.element.android.libraries.matrix.ui.scheduled.ScheduledFiles
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt
import io.element.android.libraries.matrix.ui.scheduled.rememberScheduledMessages
import io.element.android.libraries.matrix.ui.scheduled.shownText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Optional

private enum class Confirming { SendNow, Delete }

/**
 * Everything put off, of every chat: the messages to come back to, the due ones first, then those to be sent by
 * themselves, by day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaterView(
    client: MatrixClient,
    onRoomClick: (RoomId, EventId?) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val service = client.scheduledMessagesService
    val messages = rememberScheduledMessages(service)
    val coroutineScope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(messages.isNotEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        service.refresh().onFailure {
            Timber.e(it, "Failed to list the scheduled messages")
            error = "Couldn't get your scheduled messages. Check your connection and try again."
        }
        loaded = true
    }

    fun run(failure: String, action: suspend () -> Result<Unit>) {
        coroutineScope.launch {
            action().onFailure {
                Timber.e(it, failure)
                error = failure
            }
        }
    }

    val reminders by client.telemat.reminders.state.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(10_000)
            value = System.currentTimeMillis()
        }
    }
    val (withTime, toAnswer) = reminders.all.partition { it.at != null }
    val (due, toCome) = withTime.partition { it.isDue(now) }
    val reminderGroups = listOf("Due" to due, "Reminders" to toCome, "To answer" to toAnswer).filter { it.second.isNotEmpty() }
    val snackbarDispatcher = LocalSnackbarDispatcher.current
    val context = LocalContext.current
    val reminderActions = remember { ReminderActions(client, snackbarDispatcher, context) }
    val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage)

    error?.let { ErrorDialog(content = it, onSubmit = { error = null }) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(titleStr = "Reminders and scheduled", navigationIcon = { BackButton(onClick = onBackClick) })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (messages.isEmpty() && reminderGroups.isEmpty()) {
            if (loaded && error == null) {
                Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "“Remind me” in a message's menu brings it back here when you want it. " +
                            "Holding the send button sends what you wrote later.",
                        color = ElementTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            reminderGroups.forEach { (title, ofGroup) ->
                item(key = title) { GroupTitle(title) }
                items(ofGroup, key = { it.eventId.value }) { reminder ->
                    ReminderItem(
                        client = client,
                        reminder = reminder,
                        isDue = reminder.isDue(now),
                        onClick = { onRoomClick(reminder.roomId, reminder.eventId) },
                        onChange = { at -> reminderActions.set(reminder.roomId, reminder.eventId, at) },
                        onRemove = { reminderActions.remove(reminder.eventId) },
                        onDone = { reminderActions.remove(reminder.eventId, "Done") },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                }
            }
            scheduledByDay(messages).forEach { (day, ofDay) ->
                item(key = day.toString()) {
                    GroupTitle("To be sent · ${formatDay(ofDay.first().sendAtMillis)}")
                }
                items(ofDay, key = { it.delayId }) { message ->
                    ScheduledMessageItem(
                        client = client,
                        message = message,
                        onClick = { onRoomClick(message.roomId, null) },
                        onEdit = { body, sendAt -> run("Couldn't change the message") { service.replace(message.delayId, body, sendAt) } },
                        onSendNow = { run("Couldn't send the message") { service.sendNow(message.delayId) } },
                        onDelete = { run("Couldn't delete the message") { service.cancel(message.delayId) } },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmMedium,
        color = ElementTheme.colors.textSecondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun ReminderItem(
    client: MatrixClient,
    reminder: Reminder,
    isDue: Boolean,
    onClick: () -> Unit,
    onChange: (at: Long?) -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val info by remember(reminder.roomId) { client.getRoomInfoFlow(reminder.roomId) }.collectAsState(Optional.empty())
    val room = info.orElse(null)
    val name = room?.name ?: "Chat"
    val text by produceState("…", reminder.eventId) {
        val excerpt = client.messageExcerpt(reminder.roomId, reminder.eventId)
        value = when {
            excerpt == null -> "The message can't be shown here"
            client.getRoomInfo(reminder.roomId).getOrNull()?.isOneToOne != false -> excerpt.text
            else -> "${excerpt.senderName}: ${excerpt.text}"
        }
    }
    var changing by remember { mutableStateOf(false) }
    if (changing) {
        ReminderSheet(
            current = reminder,
            onPick = {
                changing = false
                onChange(it)
            },
            onRemove = {
                changing = false
                onRemove()
            },
            onDismiss = { changing = false },
        )
    }
    LaterItem(
        roomId = reminder.roomId,
        room = room,
        name = name,
        time = reminder.at?.let { formatSendAt(it) }.orEmpty(),
        text = text,
        onClick = onClick,
    ) {
        TextButton(text = "Done", onClick = onDone)
        TextButton(
            text = when {
                isDue -> "Remind me again"
                reminder.at == null -> "Set a time"
                else -> "Change"
            },
            onClick = { changing = true },
        )
    }
}

@Composable
private fun ScheduledMessageItem(
    client: MatrixClient,
    message: ScheduledMessage,
    onClick: () -> Unit,
    onEdit: (body: String, sendAtMillis: Long) -> Unit,
    onSendNow: () -> Unit,
    onDelete: () -> Unit,
) {
    val info by remember(message.roomId) { client.getRoomInfoFlow(message.roomId) }.collectAsState(Optional.empty())
    val room = info.orElse(null)
    val name = room?.name ?: "Chat"
    var editing by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<Confirming?>(null) }
    if (editing) {
        EditScheduledMessageDialog(
            message = message,
            onSave = { body, sendAt ->
                editing = false
                onEdit(body, sendAt)
            },
            onDismiss = { editing = false },
            title = name,
        )
    }
    confirming?.let { action ->
        ConfirmationDialog(
            title = if (action == Confirming.SendNow) "Send it to $name now?" else "Delete this scheduled message?",
            content = message.body?.ifEmpty { message.shownText() } ?: "It was to be sent to $name ${formatSendAt(message.sendAtMillis)}.",
            submitText = if (action == Confirming.SendNow) "Send now" else "Delete",
            destructiveSubmit = action == Confirming.Delete,
            onSubmitClick = {
                confirming = null
                if (action == Confirming.SendNow) onSendNow() else onDelete()
            },
            onDismiss = { confirming = null },
        )
    }
    LaterItem(
        roomId = message.roomId,
        room = room,
        name = name,
        time = DateFormat.getTimeFormat(LocalContext.current).format(message.sendAtMillis),
        text = message.shownText(),
        onClick = onClick,
        files = message.files,
    ) {
        if (message.body != null) TextButton(text = "Edit", onClick = { editing = true })
        TextButton(text = "Send now", onClick = { confirming = Confirming.SendNow })
        TextButton(text = "Delete", destructive = true, onClick = { confirming = Confirming.Delete })
    }
}

@Composable
private fun LaterItem(
    roomId: RoomId,
    room: RoomInfo?,
    name: String,
    time: String,
    text: String,
    onClick: () -> Unit,
    files: List<ScheduledFile> = emptyList(),
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(
            avatarData = room?.getAvatarData(AvatarSize.UserListItem) ?: AvatarData(roomId.value, name, size = AvatarSize.UserListItem),
            avatarType = AvatarType.Room(),
        )
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = name,
                    style = ElementTheme.typography.fontBodyLgMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(text = time, style = ElementTheme.typography.fontBodyMdRegular)
            }
            ScheduledFiles(files)
            Text(
                text = text,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
        }
    }
}

@Composable
private fun formatDay(millis: Long): String = when {
    DateUtils.isToday(millis) -> "Today"
    DateUtils.isToday(millis - DateUtils.DAY_IN_MILLIS) -> "Tomorrow"
    else -> DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
}
