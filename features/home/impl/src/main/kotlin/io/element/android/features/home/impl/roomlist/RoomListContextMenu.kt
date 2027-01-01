/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.PreviewParameter
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.ui.strings.CommonStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomListContextMenu(
    contextMenu: RoomListState.ContextMenu.Shown,
    canReportRoom: Boolean,
    onNameClick: (RoomListState.ContextMenu.Shown) -> Unit = {},
    onBackgroundClick: (RoomListState.ContextMenu.Shown) -> Unit = {},
    eventSink: (RoomListEvent.ContextMenuEvent) -> Unit,
    onRoomSettingsClick: (roomId: RoomId) -> Unit,
    onViewAnonymouslyClick: (roomId: RoomId) -> Unit,
    onReportRoomClick: (roomId: RoomId) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = { eventSink(RoomListEvent.HideContextMenu) },
        scrollable = false,
    ) {
        RoomListModalBottomSheetContent(
            contextMenu = contextMenu,
            canReportRoom = canReportRoom,
            onRoomMarkReadClick = {
                eventSink(RoomListEvent.HideContextMenu)
                contextMenu.chatIds.forEach { eventSink(RoomListEvent.MarkAsRead(it)) }
            },
            onRoomMarkUnreadClick = {
                eventSink(RoomListEvent.HideContextMenu)
                eventSink(RoomListEvent.MarkAsUnread(contextMenu.roomId))
            },
            onViewAnonymouslyClick = {
                eventSink(RoomListEvent.HideContextMenu)
                onViewAnonymouslyClick(contextMenu.roomId)
            },
            onRoomSettingsClick = {
                eventSink(RoomListEvent.HideContextMenu)
                onRoomSettingsClick(contextMenu.roomId)
            },
            onLeaveRoomClick = {
                eventSink(RoomListEvent.HideContextMenu)
                eventSink(RoomListEvent.LeaveRoom(contextMenu.roomId, needsConfirmation = true))
            },
            onFavoriteChange = { isFavorite ->
                contextMenu.chatIds.forEach { eventSink(RoomListEvent.SetRoomIsFavorite(it, isFavorite)) }
            },
            onArchiveClick = {
                eventSink(RoomListEvent.HideContextMenu)
                contextMenu.chatIds.forEach { eventSink(RoomListEvent.SetRoomIsArchived(it, !contextMenu.isArchived)) }
            },
            onNoAnswerNeededClick = {
                eventSink(RoomListEvent.HideContextMenu)
                eventSink(RoomListEvent.NoAnswerNeeded(contextMenu.chatIds))
            },
            onNameClick = {
                eventSink(RoomListEvent.HideContextMenu)
                onNameClick(contextMenu)
            },
            onBackgroundClick = {
                eventSink(RoomListEvent.HideContextMenu)
                onBackgroundClick(contextMenu)
            },
            onSamePersonClick = {
                eventSink(RoomListEvent.HideContextMenu)
                eventSink(RoomListEvent.PickSamePerson(contextMenu.roomId))
            },
            onSeparateClick = {
                eventSink(RoomListEvent.HideContextMenu)
                eventSink(RoomListEvent.SeparateChats(contextMenu.roomId))
            },
            onReportRoomClick = {
                eventSink(RoomListEvent.HideContextMenu)
                onReportRoomClick(contextMenu.roomId)
            },
        )
    }
}

@Composable
private fun RoomListModalBottomSheetContent(
    contextMenu: RoomListState.ContextMenu.Shown,
    canReportRoom: Boolean,
    onRoomSettingsClick: () -> Unit,
    onViewAnonymouslyClick: () -> Unit,
    onLeaveRoomClick: () -> Unit,
    onFavoriteChange: (isFavorite: Boolean) -> Unit,
    onArchiveClick: () -> Unit,
    onRoomMarkReadClick: () -> Unit,
    onRoomMarkUnreadClick: () -> Unit,
    onReportRoomClick: () -> Unit,
    onNoAnswerNeededClick: () -> Unit,
    onNameClick: () -> Unit,
    onBackgroundClick: () -> Unit,
    onSamePersonClick: () -> Unit,
    onSeparateClick: () -> Unit,
) {
    // What's about one chat, like leaving it, is in that chat when the row stands for several.
    val isSeveral = contextMenu.chatIds.size > 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        ListItem(
            content = {
                Text(
                    text = contextMenu.roomName ?: stringResource(id = CommonStrings.common_no_room_name),
                    style = ElementTheme.typography.fontBodyLgMedium,
                    fontStyle = FontStyle.Italic.takeIf { contextMenu.roomName == null }
                )
            }
        )
        if (contextMenu.hasNewContent) {
            ListItem(
                content = {
                    Text(
                        text = stringResource(id = CommonStrings.action_mark_as_read),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                onClick = onRoomMarkReadClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(CompoundIcons.MarkAsRead())
                ),
            )
        } else {
            ListItem(
                content = {
                    Text(
                        text = stringResource(id = R.string.screen_roomlist_mark_as_unread),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                onClick = onRoomMarkUnreadClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(CompoundIcons.MarkAsUnread())
                ),
            )
        }
        if (contextMenu.isUnanswered) {
            ListItem(
                content = {
                    Text(
                        text = "No answer needed",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                onClick = onNoAnswerNeededClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(CompoundIcons.CheckCircle())
                ),
            )
        }
        if (!isSeveral) {
            ListItem(
                content = {
                    Text(
                        text = stringResource(id = R.string.screen_roomlist_view_anonymously),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                onClick = onViewAnonymouslyClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(CompoundIcons.VisibilityOff())
                ),
            )
        }
        // A favourite is pinned to the top of the chat list, like in Telegram: on the server, so it works for bridged
        // chats too, whether or not their network gets the pin.
        val (textResId, icon) = if (contextMenu.isFavorite) {
            R.string.screen_roomlist_pinned to CompoundIcons.PinSolid()
        } else {
            R.string.screen_roomlist_pin to CompoundIcons.Pin()
        }
        ListItem(
            content = {
                Text(
                    text = stringResource(id = textResId),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(
                    icon,
                )
            ),
            trailingContent = ListItemContent.Switch(
                checked = contextMenu.isFavorite,
            ),
            onClick = {
                onFavoriteChange(!contextMenu.isFavorite)
            },
        )
        ListItem(
            content = {
                Text(
                    text = stringResource(
                        id = if (contextMenu.isArchived) R.string.screen_roomlist_unarchive else R.string.screen_roomlist_archive
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            onClick = onArchiveClick,
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.ExportArchive())
            ),
        )
        ListItem(
            content = {
                Text(
                    text = "Your own name",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            onClick = onNameClick,
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.Edit())
            ),
        )
        ListItem(
            content = {
                Text(
                    text = "Background",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            onClick = onBackgroundClick,
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.Image())
            ),
        )
        if (contextMenu.isOneToOne) {
            ListItem(
                content = {
                    Text(
                        text = "Same person as…",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                onClick = onSamePersonClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(CompoundIcons.UserProfile())
                ),
            )
        }
        if (isSeveral) {
            ListItem(
                content = {
                    Text(
                        text = "Separate the ${contextMenu.chatIds.size} chats",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                onClick = onSeparateClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(CompoundIcons.Link())
                ),
            )
            return@Column
        }
        ListItem(
            content = {
                Text(
                    text = stringResource(id = CommonStrings.common_settings),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            onClick = onRoomSettingsClick,
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(
                    CompoundIcons.Settings(),
                )
            ),
        )
        if (canReportRoom) {
            ListItem(
                content = {
                    Text(text = stringResource(CommonStrings.action_report_room))
                },
                onClick = onReportRoomClick,
                leadingContent = ListItemContent.Icon(
                    iconSource = IconSource.Vector(
                        CompoundIcons.ChatProblem(),
                    )
                ),
                style = ListItemStyle.Destructive,
            )
        }
        ListItem(
            content = {
                Text(text = stringResource(CommonStrings.action_leave_room))
            },
            onClick = onLeaveRoomClick,
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(
                    CompoundIcons.Leave(),
                )
            ),
            style = ListItemStyle.Destructive,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun RoomListContextMenuPreview(
    @PreviewParameter(RoomListStateContextMenuShownPreviewParam::class) contextMenu: RoomListState.ContextMenu.Shown
) = ElementPreview(fillMaxSize = true) {
    RoomListContextMenu(
        contextMenu = contextMenu,
        canReportRoom = true,
        onRoomSettingsClick = {},
        onViewAnonymouslyClick = {},
        onReportRoomClick = {},
        eventSink = {},
    )
}
