/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxBadge
import io.element.android.features.home.impl.inbox.InboxBadgedAvatar
import io.element.android.features.home.impl.inbox.LocalAllRoomInboxes
import io.element.android.features.home.impl.inbox.title
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.toImmutableList

/**
 * A chat among the search results, or a person with all their chats, each a button, like in the chat list. A long press
 * offers to show where it is in the list.
 */
@Composable
internal fun ChatResult(
    result: RoomListRoomSummary,
    isLast: Boolean,
    onRoomClick: (RoomId) -> Unit,
    onShowInList: (RoomId) -> Unit,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .combinedClickable(onClick = { onRoomClick(result.roomId) }, onLongClick = { isMenuOpen = true })
                .fillMaxWidth()
                .addSeparatorLine(color = ElementTheme.colors.separatorSecondary, isLastItem = isLast)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InboxBadgedAvatar(roomId = result.roomId, avatarSize = AvatarSize.SearchRoomListItem.dp) {
                Avatar(
                    avatarData = result.avatarData.copy(size = AvatarSize.SearchRoomListItem),
                    avatarType = AvatarType.Room(
                        heroes = result.heroes.map { it.copy(size = AvatarSize.SearchRoomListItem) }.toImmutableList(),
                        isTombstoned = result.isTombstoned,
                    ),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = result.name ?: result.roomId.value,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = ElementTheme.typography.fontBodyLgRegular,
                )
                if (result.personChats.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        result.personChats.forEach { ChatChip(it.roomId, onClick = { onRoomClick(it.roomId) }) }
                    }
                } else {
                    originOf(result)?.let {
                        Text(
                            text = it,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = ElementTheme.typography.fontBodyMdRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                    }
                }
            }
        }
        DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Show in chat list") },
                leadingIcon = { Icon(CompoundIcons.ListBulleted(), contentDescription = null) },
                onClick = {
                    isMenuOpen = false
                    onShowInList(result.roomId)
                },
            )
        }
    }
}

/** Which messenger a chat is on; the address of one on Matrix, where that tells people apart. */
@Composable
private fun originOf(result: RoomListRoomSummary): String? {
    val inbox = LocalAllRoomInboxes.current?.of(result.roomId)
    if (inbox != null && inbox != Inbox.Matrix) return inbox.title()
    return if (result.isDm) result.heroes.firstOrNull()?.id else result.canonicalAlias?.value
}

@Composable
private fun ChatChip(roomId: RoomId, onClick: () -> Unit) {
    val inboxes = LocalAllRoomInboxes.current ?: return
    val inbox = inboxes.of(roomId)
    val number = inboxes.account(roomId)?.number
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ElementTheme.colors.bgSubtleSecondary)
            .clickable(onClick = onClick)
            .heightIn(min = 32.dp)
            .padding(start = 6.dp, end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InboxBadge(inbox = inbox, size = 18.dp)
        Text(
            text = inbox.title() + number?.let { " $it" }.orEmpty(),
            style = ElementTheme.typography.fontBodySmMedium,
            color = ElementTheme.colors.textPrimary,
        )
    }
}
