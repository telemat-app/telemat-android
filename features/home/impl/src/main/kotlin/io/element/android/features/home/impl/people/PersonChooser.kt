/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.features.home.impl.components.unreadIndicatorCount
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxBadge
import io.element.android.features.home.impl.inbox.LocalAllRoomInboxes
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.people.PersonChat
import io.element.android.libraries.matrix.ui.people.PersonChatsSheet

/** The messengers of a person's chats, as small icons. */
@Composable
internal fun MessengerIcons(chats: List<RoomListRoomSummary>, modifier: Modifier = Modifier) {
    val roomInboxes = LocalAllRoomInboxes.current ?: return
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        chats.map { roomInboxes.of(it.roomId) }.distinct().sortedBy { it.key }.forEach { InboxBadge(inbox = it, size = 16.dp) }
    }
}

/** Which of the chats with a person to open: each messenger, with its last message and what's unread. */
@Composable
internal fun PersonChooser(
    person: RoomListRoomSummary,
    onPick: (RoomId) -> Unit,
    onDismiss: () -> Unit,
) {
    val inboxes = LocalAllRoomInboxes.current
    PersonChatsSheet(
        name = person.name.orEmpty(),
        chats = person.personChats.map { chat ->
            PersonChat(
                roomId = chat.roomId,
                network = (inboxes?.of(chat.roomId) as? Inbox.Network)?.name,
                name = chat.name,
                time = chat.timestamp,
                preview = chat.typing ?: chat.latestEvent.content()?.toString(),
                isTyping = chat.typing != null,
                unread = if (chat.hasNewContent) {
                    PersonChat.Unread(count = chat.unreadIndicatorCount(showUnreadCount = true, showAllActivity = true), isHighlighted = chat.isHighlighted)
                } else {
                    null
                },
            )
        },
        onPick = onPick,
        onDismiss = onDismiss,
    )
}
