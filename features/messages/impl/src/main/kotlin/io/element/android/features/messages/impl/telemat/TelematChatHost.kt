/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.assistant.ServerAssistantDialog
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.utils.OnLifecycleEvent
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.deleted.DeletedFile
import io.element.android.libraries.matrix.api.deleted.DeletedMessage
import io.element.android.libraries.matrix.ui.people.PersonChatsSheet
import io.element.android.libraries.matrix.ui.reminders.ReminderSheet

/** The sheets and dialogs of [chat], over the chat's screen. */
@Composable
fun TelematChatHost(
    chat: TelematChat,
    onOpenChat: (RoomId) -> Unit,
    onQuickReply: (String) -> Unit,
    onOpenDeletedFile: (DeletedMessage, DeletedFile) -> Unit,
) {
    LaunchedEffect(chat) { chat.assistant.load() }
    LaunchedEffect(chat) { chat.deletedMessages.load() }
    OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_PAUSE) chat.undoSend.release()
    }

    chat.wallpaper.Picker()
    chat.birthday.Picker()
    chat.name.Picker()

    val picking by chat.reminders.picking.collectAsState()
    val reminders by chat.reminders.state.collectAsState()
    picking?.let { eventId ->
        ReminderSheet(
            current = reminders.of(eventId),
            onPick = { at -> chat.reminders.set(eventId, at) },
            onRemove = { chat.reminders.remove(eventId) },
            onDismiss = chat.reminders::stopPicking,
        )
    }

    val consent by chat.assistant.pendingConsentFlow.collectAsState()
    if (consent != null) {
        ServerAssistantDialog(
            onConfirm = { chat.assistant.answerConsent(true) },
            onDismiss = { chat.assistant.answerConsent(false) },
        )
    }

    val isChoosing by chat.person.isChoosing.collectAsState()
    val chats by chat.person.chats.collectAsState(emptyList())
    if (isChoosing && chats.isNotEmpty()) {
        val current = chats.find { it.roomId == chat.person.roomId }
        PersonChatsSheet(
            name = current?.name.orEmpty(),
            chats = chats,
            current = chat.person.roomId,
            onPick = { roomId ->
                chat.person.isChoosing.value = false
                if (roomId != chat.person.roomId) onOpenChat(roomId)
            },
            onDismiss = { chat.person.isChoosing.value = false },
        )
    }

    val deletedMessage by chat.deletedMessages.shown.collectAsState()
    deletedMessage?.let { DeletedMessageSheet(chat.deletedMessages, it, onOpenDeletedFile) }

    val isShown by chat.quickReplies.isShown.collectAsState()
    if (isShown) {
        QuickRepliesSheet(
            quickReplies = chat.quickReplies,
            onPick = { text ->
                chat.quickReplies.isShown.value = false
                onQuickReply(text)
            },
            onDismiss = { chat.quickReplies.isShown.value = false },
        )
    }
}

/** Picks a text to send, and keeps the list of them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickRepliesSheet(quickReplies: QuickReplies, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val texts by quickReplies.all.collectAsState(emptyList())
    val added = rememberTextFieldState()
    ModalBottomSheet(onDismissRequest = onDismiss, scrollable = true, modifier = Modifier.imePadding()) {
        Text(
            text = "Quick replies",
            style = ElementTheme.typography.fontHeadingSmMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (texts.isEmpty()) {
            Text(
                text = "Save texts you send often. Picking one, here or by typing “/”, puts it in the message box.",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        texts.forEach { text ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(text) }
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = text,
                    style = ElementTheme.typography.fontBodyLgRegular,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp),
                )
                IconButton(onClick = { quickReplies.delete(text) }) {
                    Icon(imageVector = CompoundIcons.Delete(), contentDescription = "Delete", tint = ElementTheme.colors.iconSecondary)
                }
            }
        }
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                state = added,
                placeholder = "New quick reply",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "Add",
                enabled = added.text.isNotBlank(),
                onClick = {
                    quickReplies.add(added.text.toString().trim())
                    added.clearText()
                },
            )
        }
    }
}
