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
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.scheduled.EditScheduledMessageDialog
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt
import io.element.android.libraries.matrix.ui.scheduled.rememberScheduledMessages
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Optional

private enum class Confirming { SendNow, Delete }

/** The scheduled messages of every chat, by day, to change, send or delete them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledMessagesView(
    client: MatrixClient,
    onRoomClick: (RoomId) -> Unit,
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

    error?.let { ErrorDialog(content = it, onSubmit = { error = null }) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(titleStr = "Scheduled messages", navigationIcon = { BackButton(onClick = onBackClick) })
        },
    ) { padding ->
        if (messages.isEmpty()) {
            if (loaded && error == null) {
                Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No scheduled messages. To schedule one, write it in a chat and hold the send button.",
                        color = ElementTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            scheduledByDay(messages).forEach { (day, ofDay) ->
                item(key = day.toString()) {
                    Text(
                        text = formatDay(ofDay.first().sendAtMillis),
                        style = ElementTheme.typography.fontBodySmMedium,
                        color = ElementTheme.colors.textSecondary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(ofDay, key = { it.delayId }) { message ->
                    ScheduledMessageItem(
                        client = client,
                        message = message,
                        onClick = { onRoomClick(message.roomId) },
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
            content = message.body ?: "It was to be sent to $name ${formatSendAt(message.sendAtMillis)}.",
            submitText = if (action == Confirming.SendNow) "Send now" else "Delete",
            destructiveSubmit = action == Confirming.Delete,
            onSubmitClick = {
                confirming = null
                if (action == Confirming.SendNow) onSendNow() else onDelete()
            },
            onDismiss = { confirming = null },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(
            avatarData = room?.getAvatarData(AvatarSize.UserListItem) ?: AvatarData(message.roomId.value, name, size = AvatarSize.UserListItem),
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
                Text(
                    text = DateFormat.getTimeFormat(LocalContext.current).format(message.sendAtMillis),
                    style = ElementTheme.typography.fontBodyMdRegular,
                )
            }
            Text(
                text = message.body ?: "Encrypted on another device: its text can only be seen there",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (message.body != null) TextButton(text = "Edit", onClick = { editing = true })
                TextButton(text = "Send now", onClick = { confirming = Confirming.SendNow })
                TextButton(text = "Delete", destructive = true, onClick = { confirming = Confirming.Delete })
            }
        }
    }
}

@Composable
private fun formatDay(millis: Long): String = when {
    DateUtils.isToday(millis) -> "Today"
    DateUtils.isToday(millis - DateUtils.DAY_IN_MILLIS) -> "Tomorrow"
    else -> DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
}
