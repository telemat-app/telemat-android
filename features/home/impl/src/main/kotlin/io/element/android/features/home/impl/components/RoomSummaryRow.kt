/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.Absolute.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.zIndex
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxBadge
import io.element.android.features.home.impl.inbox.InboxBadgedAvatar
import io.element.android.features.home.impl.inbox.LocalAllRoomInboxes
import io.element.android.features.home.impl.inbox.title
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomListRoomSummaryPreviewParam
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.atomic.molecules.InviteButtonsRowMolecule
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.roomListRoomMessage
import io.element.android.libraries.designsystem.theme.roomListRoomMessageDate
import io.element.android.libraries.designsystem.theme.roomListRoomName
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.user.DisplayedStatus
import io.element.android.libraries.matrix.ui.calm.LocalCalm
import io.element.android.libraries.matrix.ui.components.DisplayNameWithStatus
import io.element.android.libraries.matrix.ui.components.InviteSenderView
import io.element.android.libraries.matrix.ui.model.InviteSender
import io.element.android.libraries.ui.strings.CommonStrings
import timber.log.Timber

// Denser than upstream, closer to Telegram, to fit more chats on screen.
internal val minHeight = 64.dp

// Where the dividers between rooms start: after the avatar, like in Telegram.
internal val roomDividerStartPadding = 76.dp

@Composable
internal fun RoomSummaryRow(
    room: RoomListRoomSummary,
    hideInviteAvatars: Boolean,
    isInviteSeen: Boolean,
    onClick: (RoomListRoomSummary) -> Unit,
    modifier: Modifier = Modifier,
    showUnreadCount: Boolean = false,
    showAllActivity: Boolean = false,
    showPinned: Boolean = false,
    eventSink: (RoomListEvent) -> Unit,
) {
    Box(modifier = modifier) {
        when (room.displayType) {
            RoomSummaryDisplayType.PLACEHOLDER -> {
                RoomSummaryPlaceholderRow()
            }
            RoomSummaryDisplayType.INVITE -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    hideAvatarImage = hideInviteAvatars,
                    onClick = onClick,
                    onLongClick = {
                        Timber.d("Long click on invite room")
                    },
                ) {
                    InviteNameAndIndicatorRow(name = room.name, isInviteSeen = isInviteSeen)
                    InviteSubtitle(isDm = room.isDm, inviteSender = room.inviteSender)
                    if (!room.isDm && room.inviteSender != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        InviteSenderView(
                            modifier = Modifier.fillMaxWidth(),
                            inviteSender = room.inviteSender,
                            hideAvatarImage = hideInviteAvatars
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    InviteButtonsRowMolecule(
                        onAcceptClick = {
                            eventSink(RoomListEvent.AcceptInvite(room))
                        },
                        onDeclineClick = {
                            eventSink(RoomListEvent.ShowDeclineInviteMenu(room))
                        }
                    )
                }
            }
            RoomSummaryDisplayType.ROOM -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    onClick = onClick,
                    onLongClick = {
                        eventSink(RoomListEvent.ShowContextMenu(room))
                    },
                ) {
                    if (room.personChats.isNotEmpty()) {
                        PersonChats(
                            room = room,
                            showUnreadCount = showUnreadCount,
                            showAllActivity = showAllActivity,
                            showPinned = showPinned,
                            onClick = onClick,
                            onLongClick = { eventSink(RoomListEvent.ShowContextMenu(room)) },
                        )
                        return@RoomSummaryScaffoldRow
                    }
                    NameAndTimestampRow(
                        name = room.name,
                        timestamp = room.timestamp,
                        isHighlighted = room.isHighlighted,
                        dmUserStatus = room.dmUserStatus,
                    )
                    MessagePreviewAndIndicatorRow(
                        room = room,
                        showUnreadCount = showUnreadCount,
                        showAllActivity = showAllActivity,
                        showPinned = showPinned,
                    )
                }
            }
            RoomSummaryDisplayType.KNOCKED -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    onClick = onClick,
                    onLongClick = {
                        Timber.d("Long click on knocked room")
                    },
                ) {
                    NameAndTimestampRow(
                        name = room.name,
                        timestamp = null,
                        isHighlighted = room.isHighlighted,
                        dmUserStatus = null,
                    )
                    if (room.canonicalAlias != null) {
                        Text(
                            text = room.canonicalAlias.value,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = ElementTheme.typography.fontBodyMdRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = stringResource(id = R.string.screen_roomlist_knock_event_sent_description),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomSummaryScaffoldRow(
    room: RoomListRoomSummary,
    onClick: (RoomListRoomSummary) -> Unit,
    onLongClick: (RoomListRoomSummary) -> Unit,
    modifier: Modifier = Modifier,
    hideAvatarImage: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val clickModifier = Modifier
        .combinedClickable(
            onClick = { onClick(room) },
            onLongClick = { onLongClick(room) },
            onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
            indication = ripple(),
            interactionSource = remember { MutableInteractionSource() }
        )
        .onKeyboardContextMenuAction { onLongClick(room) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(IntrinsicSize.Min),
    ) {
        val avatar = @Composable {
            Avatar(
                avatarData = room.avatarData,
                avatarType = if (room.isSpace) {
                    AvatarType.Space(isTombstoned = room.isTombstoned)
                } else {
                    AvatarType.Room(
                        heroes = room.heroes,
                        isTombstoned = room.isTombstoned,
                    )
                },
                hideImage = hideAvatarImage,
            )
        }
        // The row of a person with several chats has their messengers at its lines instead.
        if (room.personChats.isEmpty()) {
            InboxBadgedAvatar(roomId = room.roomId, avatarSize = room.avatarData.size.dp, avatar = avatar)
        } else {
            avatar()
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

/** The name of a person with several chats, and a line for each that opens it, in an order that never changes under a finger. */
@Composable
private fun PersonChats(
    room: RoomListRoomSummary,
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
    showPinned: Boolean,
    onClick: (RoomListRoomSummary) -> Unit,
    onLongClick: () -> Unit,
) {
    Row(horizontalArrangement = spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        DisplayNameWithStatus(
            name = room.name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name),
            status = room.dmUserStatus,
            modifier = Modifier.weight(1f),
            style = ElementTheme.typography.fontBodyLgMedium,
            nameColor = ElementTheme.colors.roomListRoomName,
            nameFontStyle = FontStyle.Italic.takeIf { room.name == null },
        )
        if (showPinned) PinnedIndicatorAtom()
    }
    val inboxes = LocalAllRoomInboxes.current
    val chats = remember(room.personChats, inboxes) {
        room.personChats.sortedWith(compareBy({ inboxes?.of(it.roomId)?.key.orEmpty() }, { it.roomId.value }))
    }
    chats.forEach { chat ->
        PersonChatLine(
            chat = chat,
            inbox = inboxes?.of(chat.roomId),
            showUnreadCount = showUnreadCount,
            showAllActivity = showAllActivity,
            onClick = { onClick(chat) },
            onLongClick = onLongClick,
        )
    }
}

@Composable
private fun PersonChatLine(
    chat: RoomListRoomSummary,
    inbox: Inbox?,
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            // The ripple reaches further than the text, which stays under the name.
            .layout { measurable, constraints ->
                val edge = personChatEdge.roundToPx()
                val placeable = measurable.measure(constraints.offset(horizontal = 2 * edge))
                layout(placeable.width - 2 * edge, placeable.height) { placeable.place(-edge, 0) }
            }
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = personChatEdge),
        horizontalArrangement = spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inbox != null) InboxBadge(inbox = inbox, size = 18.dp)
        val preview = chat.typing ?: chat.latestEvent.content().takeUnless { LocalCalm.current.hidePreviews }
        val text = preview?.toString()?.ifBlank { null } ?: inbox?.title().orEmpty()
        Text(
            text = preview as? AnnotatedString ?: AnnotatedString(text),
            color = when {
                chat.typing != null -> ElementTheme.colors.textActionAccent
                chat.isHighlighted -> ElementTheme.colors.roomListRoomName
                else -> ElementTheme.colors.roomListRoomMessage
            },
            style = ElementTheme.typography.fontBodyMdRegular,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = chat.timestamp.orEmpty(),
            style = ElementTheme.typography.fontBodySmMedium,
            color = if (chat.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.roomListRoomMessageDate,
        )
        if (chat.userDefinedNotificationMode == RoomNotificationMode.MUTE) NotificationOffIndicatorAtom()
        if (chat.hasNewContent) {
            UnreadIndicatorAtom(
                color = if (chat.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
                count = chat.unreadIndicatorCount(showUnreadCount = showUnreadCount && !LocalCalm.current.dots, showAllActivity = showAllActivity),
                contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages),
            )
        }
    }
}

private val personChatEdge = 6.dp

@Composable
private fun NameAndTimestampRow(
    name: String?,
    timestamp: String?,
    isHighlighted: Boolean,
    dmUserStatus: DisplayedStatus?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = spacedBy(16.dp)
    ) {
        val displayName = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name)
        DisplayNameWithStatus(
            name = displayName,
            status = dmUserStatus,
            modifier = Modifier.weight(1f),
            style = ElementTheme.typography.fontBodyLgMedium,
            nameColor = ElementTheme.colors.roomListRoomName,
            nameFontStyle = FontStyle.Italic.takeIf { name == null },
        )
        // Timestamp
        Text(
            text = timestamp.orEmpty(),
            style = ElementTheme.typography.fontBodySmMedium,
            color = if (isHighlighted) {
                ElementTheme.colors.textActionAccent
            } else {
                ElementTheme.colors.roomListRoomMessageDate
            },
        )
    }
}

@Composable
private fun InviteSubtitle(
    isDm: Boolean,
    inviteSender: InviteSender?,
    modifier: Modifier = Modifier
) {
    val subtitle = if (isDm) {
        inviteSender?.userId?.value
    } else {
        null
    }
    if (subtitle != null) {
        Text(
            modifier = modifier.clipToBounds(),
            text = subtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.roomListRoomMessage,
        )
    }
}

@Composable
private fun MessagePreviewAndIndicatorRow(
    room: RoomListRoomSummary,
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
    showPinned: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
    ) {
        if (room.isTombstoned) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.screen_roomlist_tombstoned_room_description),
                color = ElementTheme.colors.roomListRoomMessage,
                style = ElementTheme.typography.fontBodyMdRegular,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            if (room.latestEvent is LatestEvent.Error) {
                Icon(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp),
                    imageVector = CompoundIcons.ErrorSolid(),
                    // The last message contains the error.
                    contentDescription = null,
                    tint = ElementTheme.colors.iconCriticalPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(CommonStrings.common_message_failed_to_send),
                    color = ElementTheme.colors.textCriticalPrimary,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                if (room.latestEvent is LatestEvent.Sending) {
                    Icon(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp),
                        imageVector = CompoundIcons.Time(),
                        contentDescription = stringResource(CommonStrings.common_sending),
                        tint = ElementTheme.colors.iconTertiary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val messagePreview = room.typing ?: room.latestEvent.content().takeUnless { LocalCalm.current.hidePreviews }
                val annotatedMessagePreview = messagePreview as? AnnotatedString ?: AnnotatedString(text = messagePreview?.toString().orEmpty())
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                    text = annotatedMessagePreview,
                    color = if (room.typing != null) ElementTheme.colors.textActionAccent else ElementTheme.colors.roomListRoomMessage,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        // Call and unread
        Row(
            modifier = Modifier
                // Used to force this line to be read aloud earlier than the latest event when using Talkback
                .zIndex(-1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = if (room.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary
            if (room.hasRoomCall) {
                OnGoingCallIcon(
                    color = tint,
                    isAudio = room.activeCallIntent == CallIntent.AUDIO
                )
            }
            val isMuted = room.userDefinedNotificationMode == RoomNotificationMode.MUTE
            if (isMuted) {
                NotificationOffIndicatorAtom()
            } else if (room.numberOfUnreadMentions > 0) {
                MentionIndicatorAtom()
            }
            if (room.hasNewContent) {
                val contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages)
                UnreadIndicatorAtom(
                    color = tint,
                    count = room.unreadIndicatorCount(showUnreadCount = showUnreadCount && !LocalCalm.current.dots, showAllActivity = showAllActivity),
                    contentDescription = contentDescription,
                )
            } else if (showPinned) {
                // Like Telegram: a pinned chat without unread messages shows a pin instead of a badge.
                PinnedIndicatorAtom()
            }
        }
    }
}

/**
 * Computes the value to pass to [UnreadIndicatorAtom] as `count`.
 * - `null`: nothing is displayed.
 * - `0`: dot indicator without a count.
 * - `> 0`: the number to display.
 */
internal fun RoomListRoomSummary.unreadIndicatorCount(
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
): Long? {
    val isMuted = userDefinedNotificationMode == RoomNotificationMode.MUTE
    return when {
        // Show only unread notifications when the room is not muted and there are unread notifications
        !isMuted && numberOfUnreadNotifications > 0 -> if (showUnreadCount) numberOfUnreadNotifications else 0
        // If the room is manually marked as unread, show a dot regardless of the number of unread messages
        isMarkedUnread -> 0
        // Otherwise, show a dot for unread messages when showAllActivity is true and there are unread messages
        showAllActivity -> if (numberOfUnreadMessages > 0) 0 else null
        // Or don't display anything
        else -> null
    }
}

@Composable
private fun InviteNameAndIndicatorRow(
    name: String?,
    isInviteSeen: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            style = ElementTheme.typography.fontBodyLgMedium,
            text = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name),
            fontStyle = FontStyle.Italic.takeIf { name == null },
            color = ElementTheme.colors.roomListRoomName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!isInviteSeen) {
            UnreadIndicatorAtom(count = 0)
        }
    }
}

@Composable
private fun OnGoingCallIcon(
    color: Color,
    isAudio: Boolean
) {
    Icon(
        modifier = Modifier.size(16.dp),
        imageVector = if (isAudio) CompoundIcons.VoiceCallSolid() else CompoundIcons.VideoCallSolid(),
        contentDescription = stringResource(CommonStrings.a11y_notifications_ongoing_call),
        tint = color,
    )
}

@Composable
private fun NotificationOffIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(CommonStrings.a11y_notifications_muted),
        imageVector = CompoundIcons.NotificationsOffSolid(),
        tint = ElementTheme.colors.iconQuaternary,
    )
}

@Composable
private fun PinnedIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(R.string.screen_roomlist_a11y_pinned),
        imageVector = CompoundIcons.Pin(),
        tint = ElementTheme.colors.iconQuaternary,
    )
}

@Composable
private fun MentionIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(CommonStrings.a11y_notifications_new_mentions),
        imageVector = CompoundIcons.Mention(),
        tint = ElementTheme.colors.iconAccentPrimary,
    )
}

@PreviewsDayNight
@Composable
internal fun RoomSummaryRowPreview(@PreviewParameter(RoomListRoomSummaryPreviewParam::class) data: RoomListRoomSummary) = ElementPreview {
    RoomSummaryRow(
        room = data,
        hideInviteAvatars = false,
        // Set isInviteSeen to true for the preview when the room has name "Bob"
        isInviteSeen = data.name == "Bob",
        onClick = {},
        eventSink = {},
        showUnreadCount = data.numberOfUnreadNotifications > 0,
        showAllActivity = true,
    )
}
