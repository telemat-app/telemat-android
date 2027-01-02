/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.components.RoomSummaryRow
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.ImmutableList

/**
 * A subspace of a tab, like a WhatsApp community, among its chats: a row like a chat's, which unfolds to its chats when
 * tapped, and folds again.
 */
@Composable
fun SubspaceGroupRow(
    group: SubspaceGroup,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    eventSink: (RoomListEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        run {
            var isExpanded by rememberSaveable(group.roomId) { mutableStateOf(false) }
            var isMenuOpen by remember { mutableStateOf(false) }
            Box {
                SubspaceRow(
                    group = group,
                    isExpanded = isExpanded,
                    onClick = { isExpanded = !isExpanded },
                    onLongClick = { isMenuOpen = true },
                )
                DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    group.menuItems(eventSink).forEach { (label, icon, onClick) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            leadingIcon = { Icon(icon(), contentDescription = null) },
                            onClick = {
                                isMenuOpen = false
                                onClick()
                            },
                        )
                    }
                }
            }
            if (isExpanded) {
                group.rooms.forEach { room ->
                    RoomSummaryRow(
                        room = room,
                        hideInviteAvatars = false,
                        isInviteSeen = true,
                        onClick = onRoomClick,
                        eventSink = eventSink,
                        // Indented under the subspace, so it's clear they're its chats.
                        modifier = Modifier.padding(start = 24.dp),
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

private data class CommunityMenuItem(val label: String, val icon: @Composable () -> ImageVector, val onClick: () -> Unit)

/** What can be done with a community as the group of chats it is in the list; the same as on the web. */
private fun SubspaceGroup.menuItems(eventSink: (RoomListEvent) -> Unit): List<CommunityMenuItem> {
    val unread = rooms.filter { it.hasNewContent }
    val isArchived = rooms.all { it.isLowPriority }
    val toArchive = rooms.filter { it.isLowPriority == isArchived }
    val count = if (toArchive.size == 1) "the chat" else "all ${toArchive.size} chats"
    return buildList {
        if (unread.isNotEmpty()) {
            add(CommunityMenuItem("Mark all as read", { CompoundIcons.MarkAsRead() }) { unread.forEach { eventSink(RoomListEvent.MarkAsRead(it.roomId)) } })
        }
        add(CommunityMenuItem("Show only this community", { CompoundIcons.Filter() }) { eventSink(RoomListEvent.SelectSubspace(roomId)) })
        add(
            CommunityMenuItem("${if (isArchived) "Unarchive" else "Archive"} $count", { CompoundIcons.ArrowDown() }) {
                toArchive.forEach { eventSink(RoomListEvent.SetRoomIsArchived(it.roomId, !isArchived)) }
            }
        )
    }
}

@Composable
private fun SubspaceRow(
    group: SubspaceGroup,
    isExpanded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Avatar(
            avatarData = AvatarData(group.roomId, group.name, group.avatarUrl, AvatarSize.RoomListItem),
            avatarType = AvatarType.Space(),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textPrimary,
                maxLines = 1,
            )
            Text(
                text = if (group.rooms.size == 1) "1 chat" else "${group.rooms.size} chats",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 1,
            )
        }
        if (group.unreadChats > 0) {
            UnreadIndicatorAtom(count = group.unreadChats.toLong(), color = ElementTheme.colors.iconAccentPrimary)
        }
        Icon(
            imageVector = CompoundIcons.ChevronDown(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier.rotate(if (isExpanded) 180f else 0f),
        )
    }
}

/**
 * The subspaces of the tab as filters, like WhatsApp communities: picking one leaves only its chats in the list. There
 * can be many, so they're folded into a chip of their own; the picked one stays in sight.
 */
@Composable
fun SubspaceFilters(
    state: InboxState,
    onSelectSubspace: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val shown = if (isExpanded) state.subspaces else state.subspaces.filter { it.roomId == state.selectedSubspaceId }
    LazyRow(modifier = modifier, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "communities") {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(ElementTheme.colors.bgSubtleSecondary)
                    .clickable { isExpanded = !isExpanded }
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Communities",
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = ElementTheme.colors.textPrimary,
                    maxLines = 1,
                )
                Icon(
                    imageVector = CompoundIcons.ChevronRight(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary,
                    modifier = Modifier.size(20.dp).rotate(if (isExpanded) 180f else 0f),
                )
            }
        }
        items(shown, key = { it.roomId }) { group ->
            val isSelected = group.roomId == state.selectedSubspaceId
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isSelected) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.bgSubtleSecondary)
                    .clickable {
                        onSelectSubspace(if (isSelected) null else group.roomId)
                        isExpanded = false
                    }
                    .padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Avatar(
                    avatarData = AvatarData(group.roomId, group.name, group.avatarUrl, AvatarSize.InviteSender),
                    avatarType = AvatarType.Space(),
                )
                Text(
                    text = group.name,
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
                    maxLines = 1,
                )
                if (group.unreadChats > 0) {
                    UnreadIndicatorAtom(
                        count = group.unreadChats.toLong(),
                        color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.iconAccentPrimary,
                    )
                }
            }
        }
    }
}
