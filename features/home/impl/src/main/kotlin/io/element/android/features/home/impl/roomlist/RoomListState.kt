/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import androidx.compose.runtime.Immutable
import io.element.android.features.home.impl.datasource.BridgeAccounts
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.inbox.InboxState
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.people.SamePersonState
import io.element.android.features.home.impl.people.ShownPerson
import io.element.android.features.home.impl.search.GlobalSearchState
import io.element.android.features.home.impl.search.RoomListSearchState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsState
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.push.api.battery.BatteryOptimizationState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf

data class RoomListState(
    val contextMenu: ContextMenu,
    val declineInviteMenu: DeclineInviteMenu,
    val leaveRoomState: LeaveRoomState,
    val filtersState: RoomListFiltersState,
    val searchState: RoomListSearchState,
    val globalSearchState: GlobalSearchState,
    val spaceFiltersState: SpaceFiltersState,
    val contentState: RoomListContentState,
    val acceptDeclineInviteState: AcceptDeclineInviteState,
    val hideInvitesAvatars: Boolean,
    val canReportRoom: Boolean,
    val isShowingArchive: Boolean = false,
    val inboxState: InboxState? = null,
    /** Whether it isn't known yet if there are inboxes: then neither the tabs nor the filters instead of them show. */
    val areInboxesLoading: Boolean = false,
    val syncStatus: SyncStatus? = null,
    /** The accounts on the messengers, to manage them from the top bar. */
    val bridgeAccounts: BridgeAccounts = BridgeAccounts.NONE,
    /** Notifications in archived chats, which the Chats tab badge leaves out, like Telegram. */
    val archivedNotificationCount: Long = 0,
    /** The other chats that may be with the same person as one, to pick from. */
    val samePerson: SamePersonState? = null,
    /** The person whose chats were just changed, for the list to show their row. */
    val shownPerson: ShownPerson = ShownPerson(),
    /** The chats of each person who has several, by each of them. */
    val chatsOfPeople: Map<RoomId, List<RoomListRoomSummary>> = emptyMap(),
    /** Null in previews. */
    val accountSettings: AccountSettings? = null,
    val eventSink: (RoomListEvent) -> Unit,
) {
    val displayFilters = !isShowingArchive &&
        (contentState is RoomListContentState.Rooms || contentState is RoomListContentState.Skeleton && inboxState != null)

    sealed interface ContextMenu {
        data object Hidden : ContextMenu
        data class Shown(
            val roomId: RoomId,
            val roomName: String?,
            val isDm: Boolean,
            val isFavorite: Boolean,
            val hasNewContent: Boolean,
            val isArchived: Boolean = false,
            /** The chats the row stands for, which the actions are for. */
            val chatIds: ImmutableList<RoomId> = persistentListOf(roomId),
            val isOneToOne: Boolean = false,
            val isBridged: Boolean = false,
            val isUnanswered: Boolean = false,
        ) : ContextMenu
    }

    sealed interface DeclineInviteMenu {
        data object Hidden : DeclineInviteMenu
        data class Shown(val roomSummary: RoomListRoomSummary) : DeclineInviteMenu
    }
}

enum class SecurityBannerState {
    None,
    SetUpRecovery,
    RecoveryKeyConfirmation,
}

@Immutable
sealed interface RoomListContentState {
    data class Skeleton(val count: Int) : RoomListContentState
    data class Empty(
        val securityBannerState: SecurityBannerState,
    ) : RoomListContentState

    data class Rooms(
        val securityBannerState: SecurityBannerState,
        val fullScreenIntentPermissionsState: FullScreenIntentPermissionsState,
        val batteryOptimizationState: BatteryOptimizationState,
        val showNewNotificationSoundBanner: Boolean,
        val showSwipeAvatarBanner: Boolean,
        val showUnreadCount: Boolean,
        val summaries: ImmutableList<RoomListRoomSummary>,
        val seenRoomInvites: ImmutableSet<RoomId>,
        val showAllActivity: Boolean,
        val archivedChats: ArchivedChatsSummary? = null,
        val isRefreshing: Boolean = false,
        // Whether favourites are pinned on top of the list, and get a pin icon like in Telegram.
        val showPinnedFavorites: Boolean = false,
    ) : RoomListContentState
}

/**
 * Whether the room list is up to date, displayed above it so it is always clear how fresh it is.
 *
 * @param lastMessage when the most recent message was received, already formatted.
 */
@Immutable
data class SyncStatus(
    val kind: Kind,
    val lastMessage: String?,
    /** How the messengers' accounts are doing, when it's worth saying: one that's signed out, or bringing in history. */
    val accounts: String? = null,
    val accountsNeedAttention: Boolean = false,
) {
    enum class Kind {
        UpToDate,
        Connecting,
        // Pulled down to refresh: the sync is restarting.
        Refreshing,
        // Up to date after a refresh, shown for a moment.
        JustRefreshed,
        Offline,
    }
}

/**
 * What the "Archived chats" row at the top of the room list shows.
 */
@Immutable
data class ArchivedChatsSummary(
    val chats: ImmutableList<ArchivedChat>,
    val unreadCount: Int,
)

@Immutable
data class ArchivedChat(
    val name: String,
    val isUnread: Boolean,
)
