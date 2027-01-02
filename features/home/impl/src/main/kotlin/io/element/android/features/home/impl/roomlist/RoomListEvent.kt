/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.matrix.api.core.RoomId

sealed interface RoomListEvent {
    data class UpdateVisibleRange(val range: IntRange) : RoomListEvent
    data object DismissRequestVerificationPrompt : RoomListEvent
    data object DismissBanner : RoomListEvent
    data object DismissNewNotificationSoundBanner : RoomListEvent
    data object DismissSwipeAvatarBanner : RoomListEvent
    data object ToggleSearchResults : RoomListEvent
    data class ShowContextMenu(val roomSummary: RoomListRoomSummary) : RoomListEvent

    data class AcceptInvite(val roomSummary: RoomListRoomSummary) : RoomListEvent
    data class DeclineInvite(val roomSummary: RoomListRoomSummary, val blockUser: Boolean) : RoomListEvent
    data class ShowDeclineInviteMenu(val roomSummary: RoomListRoomSummary) : RoomListEvent
    data object HideDeclineInviteMenu : RoomListEvent
    data class ShowArchive(val show: Boolean) : RoomListEvent
    data class SelectInbox(val inbox: Inbox) : RoomListEvent

    /** Goes to where a chat is in the list, whatever the list shows now. */
    data class ShowInList(val roomId: RoomId) : RoomListEvent

    /** Only the chats of a subspace of the tab, like a WhatsApp community, or all of the tab's with null. */
    data class SelectSubspace(val roomId: String?) : RoomListEvent

    /** The accounts may have changed, e.g. after one was connected: ask the bridges again. */
    data object RefreshAccounts : RoomListEvent
    data object Refresh : RoomListEvent

    sealed interface ContextMenuEvent : RoomListEvent
    data object HideContextMenu : ContextMenuEvent
    data class LeaveRoom(val roomId: RoomId, val needsConfirmation: Boolean) : ContextMenuEvent
    data class MarkAsRead(val roomId: RoomId) : ContextMenuEvent
    data class MarkAsUnread(val roomId: RoomId) : ContextMenuEvent
    data class SetRoomIsFavorite(val roomId: RoomId, val isFavorite: Boolean) : ContextMenuEvent
    data class SetRoomIsArchived(val roomId: RoomId, val isArchived: Boolean) : ContextMenuEvent

    /** Whoever waits for an answer in the chats doesn't need one. */
    data class NoAnswerNeeded(val roomIds: List<RoomId>) : ContextMenuEvent

    /** Asks which other chat is with the same person. */
    data class PickSamePerson(val roomId: RoomId) : ContextMenuEvent

    /** The chats get the user's own name, or with null, theirs again. */
    data class SetChatName(val roomIds: List<RoomId>, val name: String?) : RoomListEvent
    data object HideSamePerson : RoomListEvent

    /** The chat's person has these chats, which share a row, and no others. */
    data class SetPersonChats(val roomId: RoomId, val chats: Set<RoomId>) : RoomListEvent
}
