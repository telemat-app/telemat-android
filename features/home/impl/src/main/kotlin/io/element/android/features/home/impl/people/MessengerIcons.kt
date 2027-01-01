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
import io.element.android.features.home.impl.inbox.InboxBadge
import io.element.android.features.home.impl.inbox.LocalAllRoomInboxes
import io.element.android.features.home.impl.model.RoomListRoomSummary

/** The messengers of a person's chats, as small icons. */
@Composable
internal fun MessengerIcons(chats: List<RoomListRoomSummary>, modifier: Modifier = Modifier) {
    val roomInboxes = LocalAllRoomInboxes.current ?: return
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        chats.map { roomInboxes.of(it.roomId) }.distinct().sortedBy { it.key }.forEach { InboxBadge(inbox = it, size = 16.dp) }
    }
}
