/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.people

import io.element.android.features.home.impl.datasource.InboxDataSource
import io.element.android.features.home.impl.datasource.RoomListDataSource
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.telemat.People
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** The chats of the people who have several, by each of these chats: also those the list hasn't loaded or leaves out. */
internal class PeopleRows(
    people: People,
    inboxDataSource: InboxDataSource,
    roomListDataSource: RoomListDataSource,
) {
    private var rows = emptyMap<RoomId, Pair<RoomSummary, RoomListRoomSummary>>()

    val chatsFlow: Flow<Map<RoomId, List<RoomListRoomSummary>>> = combine(people.groups, inboxDataSource.allRoomsFlow) { groups, rooms ->
        // Built again only for those that changed.
        rows = rooms.filter { it.roomId in groups }.associate { room ->
            room.roomId to (rows[room.roomId]?.takeIf { it.first == room } ?: (room to roomListDataSource.toListSummary(room)))
        }
        groups.mapValues { (_, chats) -> chats.mapNotNull { rows[it]?.second } }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
}

/**
 * The list with the chats of each person in one row, where their first one is.
 *
 * @param inTab the chats of the open tab, as one messenger has no business with a person's others; null for all.
 */
internal fun List<RoomListRoomSummary>.byPerson(
    chatsOf: Map<RoomId, List<RoomListRoomSummary>>,
    inTab: Set<RoomId>?,
): List<RoomListRoomSummary> {
    if (chatsOf.isEmpty()) return this
    val own = associateBy { it.roomId }
    val shown = mutableSetOf<RoomId>()
    return mapNotNull { room ->
        if (room.roomId in shown) return@mapNotNull null
        // Archived ones have their own list. The list itself knows best how its chats are, e.g. who's typing.
        val chats = chatsOf[room.roomId].orEmpty()
            .map { own[it.roomId] ?: it }
            .filter { it.displayType == RoomSummaryDisplayType.ROOM && it.isLowPriority == room.isLowPriority && (inTab == null || it.roomId in inTab) }
        if (chats.size < 2 || chats.none { it.roomId == room.roomId }) return@mapNotNull room
        shown += chats.map { it.roomId }
        personRow(chats)
    }
}

private fun personRow(chats: List<RoomListRoomSummary>): RoomListRoomSummary {
    val newestFirst = chats.sortedByDescending { it.latestEventTimestamp ?: 0 }
    // What's in a muted chat doesn't call for attention, unless there's nothing but muted ones.
    val counted = chats.filter { it.userDefinedNotificationMode != RoomNotificationMode.MUTE }.ifEmpty { chats }
    return newestFirst.first().copy(
        name = personName(chats),
        numberOfUnreadMessages = counted.sumOf { it.numberOfUnreadMessages },
        numberOfUnreadMentions = counted.sumOf { it.numberOfUnreadMentions },
        numberOfUnreadNotifications = counted.sumOf { it.numberOfUnreadNotifications },
        isMarkedUnread = chats.any { it.isMarkedUnread },
        userDefinedNotificationMode = counted.first().userDefinedNotificationMode,
        isFavorite = chats.any { it.isFavorite },
        typing = newestFirst.firstNotNullOfOrNull { it.typing },
        personChats = newestFirst.toImmutableList(),
    )
}

/** The person's name: one that isn't only a phone number, and doesn't change with who wrote last. */
internal fun personName(chats: List<RoomListRoomSummary>): String? {
    val names = chats.sortedBy { it.roomId.value }.mapNotNull { it.name }
    return names.find { name -> name.any(Char::isLetter) } ?: names.firstOrNull()
}

/** Where the rows on screen are in the list of single chats, which is the one that loads more as it's scrolled. */
internal fun ungroupedRange(range: IntRange, rows: List<RoomListRoomSummary>, chats: List<RoomListRoomSummary>): IntRange {
    if (range.isEmpty() || rows.size == chats.size) return range
    val indexOf = chats.withIndex().associate { (index, chat) -> chat.roomId to index }
    fun indexOf(row: Int): Int? = rows.getOrNull(row)?.let { room ->
        room.personChats.map { it.roomId }.ifEmpty { listOf(room.roomId) }.mapNotNull { indexOf[it] }.minOrNull()
    }
    val first = indexOf(range.first) ?: return range
    // The end of the rows is the end of the chats, whoever they're with.
    val last = if (range.last >= rows.lastIndex) chats.lastIndex else indexOf(range.last) ?: return range
    return first..maxOf(first, last)
}
