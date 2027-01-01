/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.DropdownMenu
import io.element.android.libraries.designsystem.theme.components.DropdownMenuItem
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text

/** The room's quick menu, like Telegram's: the room's most used actions, without opening its details. */
@Composable
internal fun RoomQuickMenu(
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onVideoCallClick: () -> Unit,
    onSearchClick: () -> Unit,
    onPinnedMessagesClick: () -> Unit,
    onRoomInfoClick: () -> Unit,
    onNameClick: () -> Unit,
    onWallpaperClick: () -> Unit,
    /** Null in a group. */
    onBirthdayClick: (() -> Unit)?,
) {
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isExpanded = true }) {
            Icon(CompoundIcons.OverflowVertical(), contentDescription = stringResource(R.string.screen_room_menu))
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            @Composable
            fun Item(icon: ImageVector, text: String, onClick: () -> Unit) {
                DropdownMenuItem(
                    text = { Text(text) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    onClick = {
                        isExpanded = false
                        onClick()
                    },
                )
            }
            Item(
                icon = if (isMuted) CompoundIcons.Notifications() else CompoundIcons.NotificationsOff(),
                text = stringResource(if (isMuted) R.string.screen_room_menu_unmute else R.string.screen_room_menu_mute),
                onClick = onToggleMute,
            )
            Item(CompoundIcons.VideoCall(), stringResource(R.string.screen_room_menu_video_call), onVideoCallClick)
            Item(CompoundIcons.Search(), stringResource(R.string.screen_room_menu_search), onSearchClick)
            Item(CompoundIcons.Pin(), stringResource(R.string.screen_room_menu_pinned_messages), onPinnedMessagesClick)
            Item(CompoundIcons.Edit(), "Your own name", onNameClick)
            onBirthdayClick?.let { Item(CompoundIcons.Calendar(), stringResource(R.string.screen_room_menu_birthday), it) }
            Item(CompoundIcons.Image(), stringResource(R.string.screen_room_menu_background), onWallpaperClick)
            Item(CompoundIcons.Info(), stringResource(R.string.screen_room_menu_info), onRoomInfoClick)
        }
    }
}
