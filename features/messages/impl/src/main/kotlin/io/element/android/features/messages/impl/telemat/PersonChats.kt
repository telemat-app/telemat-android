/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.telemat.OwnAccount
import io.element.android.libraries.matrix.api.telemat.bridgeOf
import io.element.android.libraries.matrix.ui.people.PersonChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The chats with the chat's person on all their messengers, to change between them. */
@SingleIn(RoomScope::class)
@Inject
class PersonChats(
    client: MatrixClient,
    private val room: JoinedRoom,
    private val dateFormatter: DateFormatter,
    private val latestEventFormatter: RoomLatestEventFormatter,
) {
    val roomId = room.roomId
    val network: String? get() = bridgeOf(room.info().creators)?.second

    /** Which of the user's accounts on the messenger the chat is from, when there are several. */
    val account: Flow<OwnAccount?> = client.telemat.ownAccounts.map { it[room.roomId] }.distinctUntilChanged()

    val isChoosing = MutableStateFlow(false)

    /** Empty unless there are several. */
    val chats: Flow<List<PersonChat>> = combine(client.telemat.people.groups, client.roomListService.allRooms.summaries) { groups, rooms ->
        val ids = groups[room.roomId].orEmpty()
        if (ids.size < 2) return@combine emptyList()
        rooms.filter { it.roomId in ids }
            .sortedByDescending { it.latestEventTimestamp ?: 0 }
            .map { it.toPersonChat() }
            .takeIf { it.size > 1 }
            .orEmpty()
    }.distinctUntilChanged()

    private fun RoomSummary.toPersonChat() = PersonChat(
        roomId = roomId,
        network = bridgeOf(info.creators)?.second,
        name = info.name,
        time = dateFormatter.format(timestamp = latestEventTimestamp, mode = DateFormatterMode.TimeOrDate, useRelative = true),
        preview = when (val event = latestEvent) {
            is LatestEventValue.Local -> latestEventFormatter.format(event, isDmRoom = true)?.toString()
            is LatestEventValue.Remote -> latestEventFormatter.format(event, isDmRoom = true)?.toString()
            else -> null
        },
        unread = if (info.numUnreadMessages > 0 || info.numUnreadNotifications > 0 || info.numUnreadMentions > 0 || info.isMarkedUnread) {
            PersonChat.Unread(
                count = info.numUnreadMessages.takeIf { it > 0 },
                isHighlighted = info.isMarkedUnread ||
                    info.userDefinedNotificationMode != RoomNotificationMode.MUTE && (info.numUnreadNotifications > 0 || info.numUnreadMentions > 0),
            )
        } else {
            null
        },
    )
}
