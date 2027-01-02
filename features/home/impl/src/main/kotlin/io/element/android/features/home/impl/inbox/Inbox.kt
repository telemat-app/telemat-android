/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.inbox

import io.element.android.libraries.matrix.api.telemat.OwnAccount
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import io.element.android.features.home.impl.roomlist.ArchivedChatsSummary
import io.element.android.features.home.impl.model.RoomListRoomSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/**
 * The room list is split by messenger, like folders in Telegram: everything, the chats native to Matrix,
 * and one inbox per bridged network (Telegram, WhatsApp...).
 */
@Immutable
sealed interface Inbox {
    /** Every room. The default inbox. */
    data object All : Inbox

    /** Every room outside a space, which leaves the rooms that aren't bridged. */
    data object Matrix : Inbox

    /** The chats with the bridges' bots, where the bridges are logged in and set up. */
    data object Bots : Inbox

    /** The rooms of one bridged network, e.g. "Telegram". */
    data class Network(val name: String) : Inbox

    /**
     * One account's rooms, when a messenger has several, e.g. two Instagram profiles: by the network and the account's
     * space; its name, the account's @username, is the [InboxSummary.label].
     */
    data class Account(val network: String, val spaceId: String) : Inbox

    /** The rooms of a space of the user's own, by the space's room ID; its name is the [InboxSummary.label]. */
    data class Space(val roomId: String) : Inbox

    /** A stable key, to save the selected inbox. */
    val key: String
        get() = when (this) {
            Matrix -> KEY_MATRIX
            Bots -> KEY_BOTS
            All -> KEY_ALL
            is Network -> KEY_NETWORK_PREFIX + name
            is Space -> KEY_SPACE_PREFIX + roomId
            is Account -> KEY_ACCOUNT_PREFIX + network + "|" + spaceId
        }

    companion object {
        private const val KEY_MATRIX = "matrix"
        private const val KEY_ALL = "all"
        private const val KEY_BOTS = "bots"
        private const val KEY_NETWORK_PREFIX = "network:"
        private const val KEY_SPACE_PREFIX = "space:"
        private const val KEY_ACCOUNT_PREFIX = "account:"

        fun fromKey(key: String): Inbox = when {
            key == KEY_MATRIX -> Matrix
            key == KEY_BOTS -> Bots
            key.startsWith(KEY_NETWORK_PREFIX) -> Network(key.removePrefix(KEY_NETWORK_PREFIX))
            key.startsWith(KEY_SPACE_PREFIX) -> Space(key.removePrefix(KEY_SPACE_PREFIX))
            key.startsWith(KEY_ACCOUNT_PREFIX) -> key.removePrefix(KEY_ACCOUNT_PREFIX).split("|", limit = 2)
                .let { parts -> Account(parts[0], parts.getOrElse(1) { "" }) }
            else -> All
        }
    }
}

/**
 * How an inbox's list starts, known from every room at once: its accounts, its "Archived chats" row and its first chats.
 * Shown while its own list loads and beside the list while swiping, so all of it slides in together.
 */
@Immutable
data class InboxPage(
    val rooms: ImmutableList<RoomListRoomSummary>,
    val archivedChats: ArchivedChatsSummary?,
    val accounts: ImmutableList<InboxSummary> = persistentListOf(),
    val subspaces: ImmutableList<SubspaceGroup> = persistentListOf(),
)

/**
 * A space in the tab's space, like a WhatsApp community: one row at the top of the tab's list, which unfolds to its
 * chats, as they aren't in the list itself.
 */
@Immutable
data class SubspaceGroup(
    val roomId: String,
    val name: String,
    val avatarUrl: String?,
    val unreadChats: Int,
    val rooms: ImmutableList<RoomListRoomSummary>,
    /** When its newest chat had its latest event: where it goes among the chats. */
    val latestTimestamp: Long = 0,
)

/** The communities of a tab, to show among its chats, and what a tap on one of their chats does. */
class InlineSubspaces(
    val groups: ImmutableList<SubspaceGroup>,
    val onRoomClick: (RoomListRoomSummary) -> Unit,
    val eventSink: (io.element.android.features.home.impl.roomlist.RoomListEvent) -> Unit,
)

val LocalInlineSubspaces = staticCompositionLocalOf<InlineSubspaces?> { null }

/**
 * Where each community goes in a list of chats, like a chat in WhatsApp or Telegram: before the first chat older than
 * its newest one, after the pinned chats. Keyed by the index of the chat it comes before; the list's size for the end.
 */
fun subspacePositions(
    rooms: List<RoomListRoomSummary>,
    groups: List<SubspaceGroup>,
    afterPinned: Boolean,
): Map<Int, List<SubspaceGroup>> = groups
    .sortedByDescending { it.latestTimestamp }
    .groupBy { group ->
        rooms.indices.firstOrNull { i ->
            val room = rooms[i]
            !(afterPinned && room.isFavorite) && (room.latestEventTimestamp ?: 0) < group.latestTimestamp
        } ?: rooms.size
    }

/** The top of a tab's list, set by the home screen: a messenger's accounts and the tab's subspaces; null when none. */
val LocalInboxListHeader = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * @param unreadChats the number of chats with unread notifications in this inbox, archived chats left out.
 * @param label the name shown on the tab of a [Inbox.Space].
 * @param account which of the user's accounts an [Inbox.Account] is, also on the badges of its chats.
 */
@Immutable
data class InboxSummary(
    val inbox: Inbox,
    val unreadChats: Int,
    val label: String? = null,
    val account: OwnAccount? = null,
)

/**
 * The inbox tabs. Null in [io.element.android.features.home.impl.roomlist.RoomListState] when no bridge is set up,
 * as there is nothing to split then.
 */
@Immutable
data class InboxState(
    val inboxes: ImmutableList<InboxSummary>,
    val selected: Inbox,
    val roomInboxes: RoomInboxes? = null,
    /** The accounts of the selected messenger, when it has several: the row under the tabs to pick one. */
    val accounts: ImmutableList<InboxSummary> = persistentListOf(),
    /** The tabs beside the selected one, as their list starts, shown next to the list while swiping to them. */
    val pages: ImmutableMap<Inbox, InboxPage> = persistentMapOf(),
    /** The subspaces of the selected tab, like WhatsApp communities, each unfolding to its chats. */
    val subspaces: ImmutableList<SubspaceGroup> = persistentListOf(),
    /** The subspace the list is filtered to, by its room ID. */
    val selectedSubspaceId: String? = null,
) {
    /** The tab that's selected: the messenger, also while one of its accounts is. */
    val selectedTab: Inbox
        get() = (selected as? Inbox.Account)?.let { Inbox.Network(it.network) } ?: selected
}
