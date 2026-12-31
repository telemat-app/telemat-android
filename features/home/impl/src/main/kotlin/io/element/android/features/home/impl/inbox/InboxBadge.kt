/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.people.LetterBadge
import io.element.android.libraries.matrix.ui.people.MessengerBadge
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/**
 * The inbox of each room, for the badge on its avatar that tells which messenger a chat is from, e.g. two chats
 * with the same person on Telegram and on WhatsApp.
 *
 * @param bridged the inbox of each bridged room: the other rooms are in the Matrix inbox.
 */
@Immutable
data class RoomInboxes(
    private val bridged: ImmutableMap<RoomId, Inbox.Network>,
    private val accountNumbers: ImmutableMap<RoomId, Int> = persistentMapOf(),
) {
    fun of(roomId: RoomId): Inbox = bridged[roomId] ?: Inbox.Matrix

    /** Which of its messenger's accounts a room is of, from 1, when the messenger has several. */
    fun accountNumber(roomId: RoomId): Int? = accountNumbers[roomId]
}

/** Null when there are no badges to show: no bridge is set up, or the list only has the rooms of one inbox. */
val LocalRoomInboxes = staticCompositionLocalOf<RoomInboxes?> { null }

/** The same whatever the list has, for people with chats on several messengers. Null when no bridge is set up. */
val LocalAllRoomInboxes = staticCompositionLocalOf<RoomInboxes?> { null }

/** [avatar] with the badge of the inbox of [roomId] at its bottom end, when [LocalRoomInboxes] has one. */
@Composable
internal fun InboxBadgedAvatar(
    roomId: RoomId,
    avatarSize: Dp,
    modifier: Modifier = Modifier,
    avatar: @Composable () -> Unit,
) {
    val roomInboxes = LocalRoomInboxes.current
    val inbox = roomInboxes?.of(roomId)
    val accountNumber = roomInboxes?.accountNumber(roomId)
    Box(modifier = modifier) {
        avatar()
        if (inbox != null) {
            val size = if (avatarSize >= 40.dp) 18.dp else 14.dp
            InboxBadge(
                inbox = inbox,
                size = size,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 3.dp, y = 3.dp),
            )
            // Which account of the messenger, when it has several: the same person can be there twice.
            if (accountNumber != null) {
                Text(
                    text = accountNumber.toString(),
                    color = ElementTheme.colors.textOnSolidPrimary,
                    style = TextStyle(fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 3.dp - size + 2.dp, y = 3.dp)
                        .background(ElementTheme.colors.bgActionPrimaryRest, CircleShape)
                        .padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun InboxBadge(
    inbox: Inbox,
    size: Dp,
    modifier: Modifier = Modifier,
    borderColor: Color = ElementTheme.colors.bgCanvasDefault,
) {
    when (inbox) {
        Inbox.All, Inbox.Matrix -> MessengerBadge(name = null, size = size, modifier = modifier, borderColor = borderColor)
        is Inbox.Account -> MessengerBadge(name = inbox.network, size = size, modifier = modifier, borderColor = borderColor)
        is Inbox.Network -> MessengerBadge(name = inbox.name, size = size, modifier = modifier, borderColor = borderColor)
        Inbox.Bots -> LetterBadge(letter = "B", size = size, modifier = modifier, borderColor = borderColor)
        is Inbox.Space -> LetterBadge(letter = "•", size = size, modifier = modifier, borderColor = borderColor)
    }
}
