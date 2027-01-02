/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.zacsweers.metro.Inject
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.features.announcement.api.Announcement
import io.element.android.features.announcement.api.AnnouncementService
import io.element.android.features.home.impl.datasource.BridgeAccounts
import io.element.android.features.home.impl.datasource.InboxDataSource
import io.element.android.features.home.impl.datasource.Inboxes
import io.element.android.features.home.impl.datasource.RoomListDataSource
import io.element.android.features.home.impl.datasource.Subspace
import io.element.android.features.home.impl.filters.RoomListFilter as HomeRoomListFilter
import io.element.android.features.home.impl.filters.RoomListFiltersEvent
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.filters.into
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxPage
import io.element.android.features.home.impl.inbox.InboxState
import io.element.android.features.home.impl.inbox.InboxSummary
import io.element.android.features.home.impl.inbox.SubspaceGroup
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.people.PeopleRows
import io.element.android.features.home.impl.people.SamePersonState
import io.element.android.features.home.impl.people.ShownPerson
import io.element.android.features.home.impl.people.byPerson
import io.element.android.features.home.impl.people.samePersonState
import io.element.android.features.home.impl.people.ungroupedRange
import io.element.android.features.home.impl.search.GlobalSearchState
import io.element.android.features.home.impl.search.RoomListSearchEvent
import io.element.android.features.home.impl.search.RoomListSearchState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.into
import io.element.android.features.home.impl.spacefilters.selectedFilter
import io.element.android.features.home.impl.unanswered.isUnanswered
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent.AcceptInvite
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent.DeclineInvite
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.features.preferences.impl.accounts.accountStateText
import io.element.android.features.preferences.impl.accounts.needsAttention
import io.element.android.features.preferences.impl.tasks.MarkRoomAsRead
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.api.ShowAllActivityInRoomListFeature
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsState
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.api.telemat.isBridged
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.ui.safety.rememberHideInvitesAvatar
import io.element.android.libraries.push.api.battery.BatteryOptimizationState
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analytics.api.watchers.AnalyticsColdStartWatcher
import io.element.android.services.analyticsproviders.api.trackers.captureInteraction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds

private const val ARCHIVED_NAMES_SHOWN = 5

// Enough chats to fill a screen.
private const val INBOX_PAGE_SIZE = 15
private val REFRESH_TIMEOUT = 15.seconds
private const val MIN_REFRESH_MS = 1_000L
private const val JUST_REFRESHED_MS = 2_500L

@Inject
class RoomListPresenter(
    private val client: MatrixClient,
    private val leaveRoomPresenter: Presenter<LeaveRoomState>,
    private val roomListDataSource: RoomListDataSource,
    private val inboxDataSource: InboxDataSource,
    private val syncService: SyncService,
    private val dateFormatter: DateFormatter,
    private val filtersPresenter: Presenter<RoomListFiltersState>,
    private val searchPresenter: Presenter<RoomListSearchState>,
    private val analyticsService: AnalyticsService,
    private val acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState>,
    private val fullScreenIntentPermissionsPresenter: Presenter<FullScreenIntentPermissionsState>,
    private val batteryOptimizationPresenter: Presenter<BatteryOptimizationState>,
    private val markRoomAsRead: MarkRoomAsRead,
    private val seenInvitesStore: SeenInvitesStore,
    private val announcementService: AnnouncementService,
    private val coldStartWatcher: AnalyticsColdStartWatcher,
    private val spaceFiltersPresenter: Presenter<SpaceFiltersState>,
    private val globalSearchPresenter: Presenter<GlobalSearchState>,
    private val featureFlagService: FeatureFlagService,
    private val sessionStore: SessionStore,
    private val snackbarDispatcher: SnackbarDispatcher,
) : Presenter<RoomListState> {
    private val encryptionService = client.encryptionService
    private val peopleRows = PeopleRows(client.telemat.people, inboxDataSource, roomListDataSource)
    private val undoScope = client.sessionCoroutineScope

    @Composable
    override fun present(): RoomListState {
        val coroutineScope = rememberCoroutineScope()
        val leaveRoomState = leaveRoomPresenter.present()
        val filtersState = filtersPresenter.present()
        val searchState = searchPresenter.present()
        // Telemat: spaces are the inbox tabs, like the space bar on the web, so they aren't offered as a filter too.
        val spaceFiltersState: SpaceFiltersState = SpaceFiltersState.Disabled
        val acceptDeclineInviteState = acceptDeclineInvitePresenter.present()
        val globalSearchState = globalSearchPresenter.present()

        LaunchedEffect(Unit) {
            roomListDataSource.launchIn(this)
        }

        var isShowingArchive by rememberSaveable { mutableStateOf(false) }
        val inboxes by remember { inboxDataSource.inboxesFlow }.collectAsState()
        var selectedInboxKey by rememberSaveable { mutableStateOf(Inbox.All.key) }
        // The inbox the list's filter was last set for: until the list has its rooms, it still has the previous one's.
        var appliedInbox by remember { mutableStateOf<Inbox?>(null) }
        // Falls back to the default inbox when the selected one is gone, e.g. a bridge was removed.
        val selectedInbox = Inbox.fromKey(selectedInboxKey).takeIf { it in inboxes.filters } ?: Inbox.All
        // A subspace of the tab picked in the filters, like a WhatsApp community: the list has only its chats.
        var selectedSubspaceId by rememberSaveable { mutableStateOf<String?>(null) }
        val selectedSubspace = inboxes.subspaces[selectedInbox]?.find { it.roomId.value == selectedSubspaceId }
        val inboxFilter = if (selectedSubspace != null) {
            val chatRoomIds = (inboxes.filters[Inbox.All] as? RoomListFilter.Identifiers)?.values?.toSet()
            RoomListFilter.Identifiers(selectedSubspace.roomIds.filter { chatRoomIds == null || it in chatRoomIds }.sortedBy { it.value })
        } else if (filtersState.hasAnyFilterSelected) {
            // Filtered, the chats of the tab's communities are in the list themselves, as they're filtered one by one.
            withSubspaces(inboxes, selectedInbox)
        } else {
            inboxes.filters[selectedInbox]
        }
        LaunchedEffect(inboxFilter) {
            roomListDataSource.updateArchivedRoomsFilter(inboxFilter)
        }

        val syncState by syncService.syncState.collectAsState()
        val syncIndicator by client.roomListService.syncIndicator.collectAsState()
        val lastMessageTimestamp by remember { inboxDataSource.lastMessageTimestampFlow }.collectAsState(null)
        var isRefreshing by remember { mutableStateOf(false) }
        // Shown for a moment after a refresh, so pulling down always ends with an answer.
        var isJustRefreshed by remember { mutableStateOf(false) }
        val bridgeAccounts by remember { inboxDataSource.bridgeAccountsFlow }.collectAsState(BridgeAccounts.NONE)
        val troubled = bridgeAccounts.logins.filterValues { logins -> logins.any { it.needsAttention } }
        val backfilling = bridgeAccounts.logins.filterValues { logins -> logins.any { it.state == "BACKFILLING" } }
        val syncStatus = SyncStatus(
            accounts = when {
                troubled.isNotEmpty() -> troubled.map { (network, logins) ->
                    "$network: " + accountStateText(logins.first { it.needsAttention }.state)
                }.joinToString(" · ")
                backfilling.isNotEmpty() -> "Bringing in the history of " + backfilling.keys.joinToString(", ")
                else -> null
            },
            accountsNeedAttention = troubled.isNotEmpty(),
            kind = when {
                syncState == SyncState.Offline -> SyncStatus.Kind.Offline
                isRefreshing -> SyncStatus.Kind.Refreshing
                syncState == SyncState.Running && syncIndicator == RoomListService.SyncIndicator.Hide ->
                    if (isJustRefreshed) SyncStatus.Kind.JustRefreshed else SyncStatus.Kind.UpToDate
                else -> SyncStatus.Kind.Connecting
            },
            lastMessage = lastMessageTimestamp?.let { dateFormatter.format(it, DateFormatterMode.TimeOrDate, useRelative = true) },
        )
        LaunchedEffect(isRefreshing) {
            if (!isRefreshing) return@LaunchedEffect
            val startedAt = System.currentTimeMillis()
            // Restart the sync, which also gets it out of an error or a stuck request.
            syncService.stopSync()
            syncService.startSync()
            withTimeoutOrNull(REFRESH_TIMEOUT) {
                syncService.syncState.first { it == SyncState.Running }
                client.roomListService.syncIndicator.first { it == RoomListService.SyncIndicator.Hide }
            }
            // A refresh that's done at once would look like nothing happened.
            delay((MIN_REFRESH_MS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0))
            isJustRefreshed = true
            isRefreshing = false
        }
        LaunchedEffect(isJustRefreshed) {
            if (isJustRefreshed) {
                delay(JUST_REFRESHED_MS)
                isJustRefreshed = false
            }
        }
        val archivedRooms by remember { roomListDataSource.archivedRoomsFlow }.collectAsState(emptyList())

        var securityBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val showNewNotificationSoundBanner by remember {
            announcementService.announcementsToShowFlow().map { announcements ->
                announcements.contains(Announcement.NewNotificationSound)
            }
        }.collectAsState(false)
        val showSwipeAvatarBanner by remember {
            combine(
                announcementService.announcementsToShowFlow(),
                sessionStore.sessionsFlow(),
            ) { announcements, sessions ->
                // The swipe gesture on the avatar is only available when there are several accounts
                sessions.size >= 2 && announcements.contains(Announcement.SwipeAvatarToSwitchAccount)
            }
        }.collectAsState(false)

        // Avatar indicator
        val hideInvitesAvatar by client.rememberHideInvitesAvatar()

        val contextMenu = remember { mutableStateOf<RoomListState.ContextMenu>(RoomListState.ContextMenu.Hidden) }
        val declineInviteMenu = remember { mutableStateOf<RoomListState.DeclineInviteMenu>(RoomListState.DeclineInviteMenu.Hidden) }

        val showAllActivity by produceState(initialValue = false) {
            featureFlagService.isFeatureEnabledFlow(ShowAllActivityInRoomListFeature).collect { value = it }
        }

        val chatsOfPeople by produceState(emptyMap<RoomId, List<RoomListRoomSummary>>()) {
            peopleRows.chatsFlow.collect { value = it }
        }
        // The rows on screen, which the visible range is of.
        val shownRows = remember { AtomicReference<List<RoomListRoomSummary>>(emptyList()) }
        // Every room as it is now, for the menu of one.
        val allRooms = remember { AtomicReference<List<RoomSummary>>(emptyList()) }
        LaunchedEffect(Unit) {
            inboxDataSource.allRoomsFlow.collect { allRooms.set(it) }
        }
        val shownPerson = remember { ShownPerson() }
        var samePerson by remember { mutableStateOf<SamePersonState?>(null) }

        fun handleEvent(event: RoomListEvent) {
            when (event) {
                is RoomListEvent.UpdateVisibleRange -> coroutineScope.launch {
                    val rows = shownRows.get()
                    val range = if (rows.none { it.personChats.isNotEmpty() }) {
                        event.range
                    } else {
                        ungroupedRange(event.range, rows, roomListDataSource.roomSummariesFlow.first())
                    }
                    roomListDataSource.updateVisibleRange(range)
                }
                is RoomListEvent.NoAnswerNeeded -> undoScope.launch {
                    client.telemat.reminders.setNoAnswer(event.roomIds).showUndoable("It's no longer under Unanswered")
                }
                is RoomListEvent.PickSamePerson -> coroutineScope.launch {
                    samePerson = withContext(Dispatchers.Default) {
                        samePersonState(event.roomId, allRooms.get(), client.telemat.people.groups.value, roomListDataSource::toListSummary)
                    }
                }
                is RoomListEvent.SetChatName -> undoScope.launch {
                    client.telemat.settings.setChatName(event.roomIds, event.name)
                        .showUndoable(if (event.name == null) "It has its name again" else "It's “${event.name}” now")
                }
                RoomListEvent.HideSamePerson -> samePerson = null
                is RoomListEvent.SetPersonChats -> {
                    samePerson = null
                    undoScope.launch {
                        client.telemat.people.setChats(event.roomId, event.chats)
                            .onSuccess { shownPerson.roomId = event.roomId }
                            .showUndoable(if (event.chats.size > 1) "${event.chats.size} chats in one row now" else "Each chat has its own row now")
                    }
                }
                RoomListEvent.DismissRequestVerificationPrompt -> securityBannerDismissed = true
                RoomListEvent.DismissBanner -> securityBannerDismissed = true
                RoomListEvent.DismissNewNotificationSoundBanner -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.NewNotificationSound)
                }
                RoomListEvent.DismissSwipeAvatarBanner -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.SwipeAvatarToSwitchAccount)
                }
                RoomListEvent.ToggleSearchResults -> searchState.eventSink(RoomListSearchEvent.ToggleSearchVisibility)
                is RoomListEvent.ShowContextMenu -> {
                    coroutineScope.showContextMenu(event, contextMenu, allRooms.get())
                }
                is RoomListEvent.HideContextMenu -> {
                    contextMenu.value = RoomListState.ContextMenu.Hidden
                }
                is RoomListEvent.LeaveRoom -> {
                    leaveRoomState.eventSink(LeaveRoomEvent.LeaveRoom(event.roomId, needsConfirmation = event.needsConfirmation))
                }
                is RoomListEvent.SetRoomIsFavorite -> coroutineScope.setRoomIsFavorite(event.roomId, event.isFavorite)
                is RoomListEvent.MarkAsRead -> coroutineScope.markAsRead(event.roomId)
                is RoomListEvent.MarkAsUnread -> coroutineScope.markAsUnread(event.roomId)
                is RoomListEvent.AcceptInvite -> {
                    acceptDeclineInviteState.eventSink(
                        AcceptInvite(event.roomSummary.toInviteData())
                    )
                }
                is RoomListEvent.DeclineInvite -> {
                    acceptDeclineInviteState.eventSink(
                        DeclineInvite(event.roomSummary.toInviteData(), blockUser = event.blockUser, shouldConfirm = false)
                    )
                }
                is RoomListEvent.ShowDeclineInviteMenu -> declineInviteMenu.value = RoomListState.DeclineInviteMenu.Shown(event.roomSummary)
                RoomListEvent.HideDeclineInviteMenu -> declineInviteMenu.value = RoomListState.DeclineInviteMenu.Hidden
                is RoomListEvent.ShowArchive -> {
                    isShowingArchive = event.show
                    // The archive has its own communities to pick from.
                    selectedSubspaceId = null
                    // It's opened from the whole list, and going back leads there.
                    filtersState.eventSink(RoomListFiltersEvent.ClearSelectedFilters)
                }
                is RoomListEvent.SelectInbox -> {
                    // A subspace filter is of its tab.
                    if (Inbox.fromKey(selectedInboxKey).let { it != event.inbox && it.tabOf() != event.inbox.tabOf() }) selectedSubspaceId = null
                    selectedInboxKey = event.inbox.key
                }
                is RoomListEvent.ShowInList -> {
                    val isArchived = allRooms.get().find { it.roomId == event.roomId }?.info?.isLowPriority == true
                    filtersState.eventSink(RoomListFiltersEvent.ClearSelectedFilters)
                    isShowingArchive = isArchived
                    selectedSubspaceId = null
                    val tab = Inbox.fromKey(selectedInboxKey)
                    if (tab != Inbox.All && inboxes.roomInboxes?.of(event.roomId) != tab) selectedInboxKey = Inbox.All.key
                    shownPerson.roomId = event.roomId
                }
                is RoomListEvent.SelectSubspace -> selectedSubspaceId = event.roomId
                RoomListEvent.RefreshAccounts -> inboxDataSource.refreshAccounts()
                RoomListEvent.Refresh -> isRefreshing = true
                is RoomListEvent.SetRoomIsArchived -> coroutineScope.setRoomIsArchived(event.roomId, event.isArchived)
            }
        }

        val isPinFavoritesEnabled by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.PinFavorites)
        }.collectAsState(initial = true)
        // The plain chat list, like Telegram's main list: the "Archived chats" row and the pinned chats go on top.
        val isPlainChatList = !isShowingArchive &&
            !filtersState.hasAnyFilterSelected &&
            selectedSubspace == null &&
            spaceFiltersState.selectedFilter() == null

        // The chats that wait for an answer, while only those are shown; none until they're known.
        val isUnansweredSelected = HomeRoomListFilter.Unanswered in filtersState.selectedFilters()
        val unanswered by produceState(RoomListFilter.Identifiers(emptyList()), isUnansweredSelected) {
            if (!isUnansweredSelected) {
                value = RoomListFilter.Identifiers(emptyList())
                return@produceState
            }
            combine(inboxDataSource.allRoomsFlow, client.telemat.reminders.state) { rooms, reminders ->
                RoomListFilter.Identifiers(rooms.filter { it.isUnanswered(reminders) }.map { it.roomId }.sortedBy { it.value })
            }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .collect { value = it }
        }
        val unansweredFilter = unanswered.takeIf { isUnansweredSelected }

        LaunchedEffect(
            filtersState.filterSelectionStates,
            spaceFiltersState.selectedFilter(),
            isShowingArchive,
            isPinFavoritesEnabled,
            inboxFilter,
            unansweredFilter,
        ) {
            val selectedFilters = filtersState.selectedFilters().map { filter -> filter.into() }
            val selectedSpaceFilter = spaceFiltersState.selectedFilter().into()
            val allFilters = RoomListFilter.All(
                selectedFilters + listOfNotNull(selectedSpaceFilter, inboxFilter, unansweredFilter) +
                    if (isShowingArchive) RoomListFilter.LowPriority else RoomListFilter.NonLowPriority
            )
            roomListDataSource.updateFilter(allFilters, pinFavorites = isPlainChatList && isPinFavoritesEnabled)
            appliedInbox = selectedInbox
        }

        // The first chats of the selected tab and of the tabs beside it, from every room: shown while a tab's own list
        // loads, and next to the list while swiping between tabs, so a tab never shows another tab's chats or a blank.
        val tabs = inboxes.summaries.map { it.inbox }
        val tabIndex = tabs.indexOf((selectedInbox as? Inbox.Account)?.let { Inbox.Network(it.network) } ?: selectedInbox)
        val pageInboxes = listOfNotNull(selectedInbox, tabs.getOrNull(tabIndex - 1), tabs.getOrNull(tabIndex + 1))
            .takeIf { isPlainChatList && tabIndex >= 0 }
            .orEmpty()
        val pinFavorites = isPinFavoritesEnabled
        // The accounts with chats, and those with archived ones: only they are offered. Null until it's known.
        val accountsWithChats by produceState<Pair<Set<Inbox>, Set<Inbox>>?>(null, inboxes) {
            val accounts = inboxes.accounts.values.flatten().map { it.inbox }
            if (accounts.isEmpty()) return@produceState
            inboxDataSource.allRoomsFlow.collectLatest { rooms ->
                value = withContext(Dispatchers.Default) {
                    val (archived, others) = rooms.partition { it.info.isLowPriority }
                    fun List<RoomSummary>.accounts(): Set<Inbox> {
                        val roomIds = map { it.roomId }.toSet()
                        return accounts.filter { account -> withSubspaces(inboxes, account)?.values.orEmpty().any { it in roomIds } }.toSet()
                    }
                    others.accounts() to archived.accounts()
                }
            }
        }
        fun offeredAccounts(network: String): ImmutableList<InboxSummary> {
            val offered = accountsWithChats?.let { if (isShowingArchive) it.second else it.first }
            return inboxes.accounts[network].orEmpty()
                .filter { offered == null || it.inbox in offered || it.inbox == selectedInbox }
                // Unread chats are counted outside the archive.
                .map { if (isShowingArchive) it.copy(unreadChats = 0) else it }
                .takeIf { it.size > 1 || selectedInbox is Inbox.Account }
                .orEmpty()
                .toImmutableList()
        }
        val pages by produceState(emptyMap<Inbox, InboxPage>(), pageInboxes, inboxes, pinFavorites, accountsWithChats, chatsOfPeople) {
            inboxDataSource.allRoomsFlow.collectLatest { rooms ->
                value = withContext(Dispatchers.Default) {
                    pageInboxes.associateWith { inbox ->
                        val accounts = (inbox as? Inbox.Network)?.let { offeredAccounts(it.name) } ?: persistentListOf()
                        inboxPage(rooms, inboxes.filters[inbox], withSubspaces(inboxes, inbox), pinFavorites, accounts, chatsOfPeople)
                            .copy(subspaces = subspaceGroups(rooms, inboxes.subspaces[inbox].orEmpty()))
                    }
                }
            }
        }
        // The tab's subspaces with their chats, and with their archived ones.
        val subspaceGroups by produceState(
            Pair<ImmutableList<SubspaceGroup>, ImmutableList<SubspaceGroup>>(persistentListOf(), persistentListOf()),
            selectedInbox,
            inboxes,
        ) {
            val subspaces = inboxes.subspaces[selectedInbox].orEmpty()
            if (subspaces.isEmpty()) {
                value = persistentListOf<SubspaceGroup>() to persistentListOf()
                return@produceState
            }
            inboxDataSource.allRoomsFlow.collectLatest { rooms ->
                value = withContext(Dispatchers.Default) { subspaceGroups(rooms, subspaces) to subspaceGroups(rooms, subspaces, archived = true) }
            }
        }
        val inboxRoomIds = remember(inboxFilter) { (inboxFilter as? RoomListFilter.Identifiers)?.values?.toSet() }

        val canReportRoom by produceState(false) { value = client.canReportRoom() }
        val showUnreadCount by produceState(false) {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.UnreadIndicatorCount).collect { value = it }
        }

        val contentState = roomListContentState(
            securityBannerDismissed,
            showNewNotificationSoundBanner,
            showSwipeAvatarBanner,
            showUnreadCount,
            showAllActivity,
            archivedRooms = archivedRooms,
            isRefreshing = isRefreshing,
            showArchivedChatsRow = isPlainChatList,
            showPinnedFavorites = isPlainChatList && isPinFavoritesEnabled,
            isListOfInbox = { rooms -> appliedInbox == selectedInbox && (inboxRoomIds == null || rooms.all { it.roomId in inboxRoomIds }) },
            inboxPage = pages[selectedInbox],
            chatsOfPeople = chatsOfPeople,
            inTab = inboxRoomIds,
        )
        shownRows.set((contentState as? RoomListContentState.Rooms)?.summaries.orEmpty())

        return RoomListState(
            contextMenu = contextMenu.value,
            declineInviteMenu = declineInviteMenu.value,
            leaveRoomState = leaveRoomState,
            filtersState = filtersState,
            searchState = searchState,
            globalSearchState = globalSearchState,
            spaceFiltersState = spaceFiltersState,
            contentState = contentState,
            acceptDeclineInviteState = acceptDeclineInviteState,
            hideInvitesAvatars = hideInvitesAvatar,
            canReportRoom = canReportRoom,
            isShowingArchive = isShowingArchive,
            syncStatus = syncStatus,
            bridgeAccounts = bridgeAccounts,
            chatsOfPeople = chatsOfPeople,
            inboxState = inboxes.summaries.takeIf { it.isNotEmpty() }?.let { summaries ->
                val network = when (selectedInbox) {
                    is Inbox.Network -> selectedInbox.name
                    is Inbox.Account -> selectedInbox.network
                    else -> null
                }
                InboxState(
                    inboxes = summaries.toImmutableList(),
                    selected = selectedInbox,
                    roomInboxes = inboxes.roomInboxes,
                    accounts = network?.let { offeredAccounts(it) } ?: persistentListOf(),
                    pages = pages.filterKeys { it != selectedInbox }.toImmutableMap(),
                    subspaces = if (isShowingArchive) subspaceGroups.second else subspaceGroups.first,
                    selectedSubspaceId = selectedSubspace?.roomId?.value,
                )
            },
            areInboxesLoading = inboxes.isLoading,
            // Same per-room count as the SDK's total unread notifications, so it can be subtracted from it.
            archivedNotificationCount = archivedRooms.sumOf { room ->
                room.info.numUnreadNotifications.coerceAtLeast(if (room.info.isMarkedUnread) 1 else 0)
            },
            samePerson = samePerson,
            shownPerson = shownPerson,
            accountSettings = client.telemat.settings,
            eventSink = ::handleEvent,
        )
    }

    /** Says what was done, with a way back, or that it wasn't. */
    private fun Result<suspend () -> Result<Unit>>.showUndoable(done: String) {
        onSuccess { undo -> snackbarDispatcher.post(SnackbarMessage(done) { undoScope.launch { undo() } }) }
        onFailure { snackbarDispatcher.post(SnackbarMessage("That didn't work. Are you online?")) }
    }

    @Composable
    private fun rememberSecurityBannerState(
        securityBannerDismissed: Boolean,
    ): State<SecurityBannerState> {
        val currentSecurityBannerDismissed by rememberUpdatedState(securityBannerDismissed)
        val recoveryState by encryptionService.recoveryStateStateFlow.collectAsState()
        return remember {
            derivedStateOf {
                calculateBannerState(
                    securityBannerDismissed = currentSecurityBannerDismissed,
                    recoveryState = recoveryState,
                )
            }
        }
    }

    private fun calculateBannerState(
        securityBannerDismissed: Boolean,
        recoveryState: RecoveryState,
    ): SecurityBannerState {
        if (securityBannerDismissed) {
            return SecurityBannerState.None
        }

        when (recoveryState) {
            RecoveryState.DISABLED -> return SecurityBannerState.SetUpRecovery
            RecoveryState.INCOMPLETE -> return SecurityBannerState.RecoveryKeyConfirmation
            RecoveryState.UNKNOWN,
            RecoveryState.WAITING_FOR_SYNC,
            RecoveryState.ENABLED -> Unit
        }

        return SecurityBannerState.None
    }

    @Composable
    private fun roomListContentState(
        securityBannerDismissed: Boolean,
        showNewNotificationSoundBanner: Boolean,
        showSwipeAvatarBanner: Boolean,
        showUnreadCount: Boolean,
        showAllActivity: Boolean,
        archivedRooms: List<RoomSummary>,
        isRefreshing: Boolean,
        showArchivedChatsRow: Boolean,
        showPinnedFavorites: Boolean,
        isListOfInbox: (List<RoomListRoomSummary>) -> Boolean,
        inboxPage: InboxPage?,
        chatsOfPeople: Map<RoomId, List<RoomListRoomSummary>>,
        inTab: Set<RoomId>?,
    ): RoomListContentState {
        val archivedChats = if (!showArchivedChatsRow) {
            null
        } else if (inboxPage != null) {
            // Known with the tab's first chats, so the row doesn't come in after them.
            inboxPage.archivedChats
        } else {
            archivedChatsSummary(archivedRooms)
        }
        val roomSummaries by produceState(initialValue = AsyncData.Loading()) {
            roomListDataSource.roomSummariesFlow.collect { value = AsyncData.Success(it) }
        }
        val loadingState by roomListDataSource.loadingState.collectAsState()
        val currentIsListOfInbox by rememberUpdatedState(isListOfInbox)
        val currentInboxPage by rememberUpdatedState(inboxPage?.rooms)
        val currentChatsOfPeople by rememberUpdatedState(chatsOfPeople)
        val currentInTab by rememberUpdatedState(inTab)
        // While the list still has another inbox's rooms, the first chats of this one are shown in their place.
        val summaries by remember {
            derivedStateOf {
                val rooms = roomSummaries.dataOrNull()
                val page = currentInboxPage
                if (!page.isNullOrEmpty() && (rooms == null || !currentIsListOfInbox(rooms))) page else rooms?.byPerson(currentChatsOfPeople, currentInTab)
            }
        }
        val showEmpty by remember {
            derivedStateOf {
                // When every room is pinned, the main list is empty but the pinned rooms are still displayed.
                (loadingState as? RoomList.LoadingState.Loaded)?.numberOfRooms == 0 && summaries.isNullOrEmpty()
            }
        }
        val showSkeleton by remember {
            derivedStateOf {
                currentInboxPage.isNullOrEmpty() && (loadingState == RoomList.LoadingState.NotLoaded || roomSummaries is AsyncData.Loading)
            }
        }
        val seenRoomInvites by remember { seenInvitesStore.seenRoomIds() }.collectAsState(emptySet())
        val securityBannerState by rememberSecurityBannerState(securityBannerDismissed)
        return when {
            showEmpty -> RoomListContentState.Empty(
                securityBannerState = securityBannerState,
            )
            showSkeleton -> RoomListContentState.Skeleton(count = 16)
            else -> {
                coldStartWatcher.onRoomListVisible()

                RoomListContentState.Rooms(
                    securityBannerState = securityBannerState,
                    showNewNotificationSoundBanner = showNewNotificationSoundBanner,
                    showSwipeAvatarBanner = showSwipeAvatarBanner,
                    showUnreadCount = showUnreadCount,
                    fullScreenIntentPermissionsState = fullScreenIntentPermissionsPresenter.present(),
                    batteryOptimizationState = batteryOptimizationPresenter.present(),
                    summaries = summaries.orEmpty().toImmutableList(),
                    showAllActivity = showAllActivity,
                    seenRoomInvites = seenRoomInvites.toImmutableSet(),
                    archivedChats = archivedChats,
                    isRefreshing = isRefreshing,
                    showPinnedFavorites = showPinnedFavorites,
                )
            }
        }
    }

    /**
     * How an inbox's list starts: its "Archived chats" row, then its first chats like the list shows them, the archived
     * ones left out and the favourites first when pinned.
     */
    private fun inboxPage(
        rooms: List<RoomSummary>,
        filter: RoomListFilter?,
        filterWithSubspaces: RoomListFilter.Identifiers?,
        pinFavorites: Boolean,
        accounts: ImmutableList<InboxSummary>,
        chatsOfPeople: Map<RoomId, List<RoomListRoomSummary>>,
    ): InboxPage {
        val ids = (filter as? RoomListFilter.Identifiers)?.values?.toSet()
        val inInbox = rooms.filter { !it.info.isLowPriority && (ids == null || it.roomId in ids) }
        // Those of its communities too, as the archive has them.
        val idsWithSubspaces = filterWithSubspaces?.values?.toSet()
        val archived = rooms.filter { it.info.isLowPriority && (idsWithSubspaces == null || it.roomId in idsWithSubspaces) }
        val ordered = if (pinFavorites) inInbox.sortedByDescending { it.info.isFavorite } else inInbox
        return InboxPage(
            rooms = roomListDataSource.toListSummaries(ordered, INBOX_PAGE_SIZE, pinFavorites).byPerson(chatsOfPeople, ids).toImmutableList(),
            archivedChats = archivedChatsSummary(archived),
            accounts = accounts,
        )
    }

    /** Every chat of an inbox, also those its list has under its communities; null when it has no filter. */
    private fun withSubspaces(inboxes: Inboxes, inbox: Inbox): RoomListFilter.Identifiers? {
        val own = inboxes.filters[inbox] as? RoomListFilter.Identifiers ?: return null
        val chats = (inboxes.filters[Inbox.All] as? RoomListFilter.Identifiers)?.values?.toSet()
        val inSubspaces = inboxes.subspaces[inbox].orEmpty().flatMap { it.roomIds }.filter { chats == null || it in chats }
        return RoomListFilter.Identifiers((own.values + inSubspaces).distinct().sortedBy { it.value })
    }

    /** The subspaces of a tab with their chats, like the list orders them: the archived ones left out, or only those. */
    private fun subspaceGroups(
        rooms: List<RoomSummary>,
        subspaces: List<Subspace>,
        archived: Boolean = false,
    ): ImmutableList<SubspaceGroup> =
        subspaces.map { subspace ->
            val inIt = rooms.filter { it.roomId in subspace.roomIds && !it.info.isSpace && it.info.isLowPriority == archived }
            SubspaceGroup(
                roomId = subspace.roomId.value,
                name = subspace.name,
                avatarUrl = subspace.avatarUrl,
                unreadChats = inIt.count { it.info.numUnreadNotifications > 0 || it.info.isMarkedUnread },
                rooms = inIt.map(roomListDataSource::toListSummary).toImmutableList(),
                latestTimestamp = inIt.maxOfOrNull { it.latestEventTimestamp ?: 0 } ?: 0,
            )
        }
            // A community whose chats are all archived is in the archive, like its chats.
            .filter { it.rooms.isNotEmpty() }
            .toImmutableList()

    private fun archivedChatsSummary(rooms: List<RoomSummary>): ArchivedChatsSummary? {
        if (rooms.isEmpty()) return null
        val isUnread = { room: RoomSummary -> room.info.numUnreadMessages > 0 || room.info.isMarkedUnread }
        return ArchivedChatsSummary(
            chats = rooms.take(ARCHIVED_NAMES_SHOWN)
                .filter { !it.info.name.isNullOrBlank() }
                .map { ArchivedChat(name = it.info.name.orEmpty(), isUnread = isUnread(it)) }
                .toImmutableList(),
            unreadCount = rooms.count(isUnread),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun CoroutineScope.showContextMenu(
        event: RoomListEvent.ShowContextMenu,
        contextMenuState: MutableState<RoomListState.ContextMenu>,
        allRooms: List<RoomSummary>,
    ) = launch {
        val chatIds = event.roomSummary.personChats.map { it.roomId }.ifEmpty { listOf(event.roomSummary.roomId) }
        val chats = allRooms.filter { it.roomId in chatIds }
        val initialState = RoomListState.ContextMenu.Shown(
            roomId = event.roomSummary.roomId,
            roomName = event.roomSummary.name,
            isDm = event.roomSummary.isDm,
            isFavorite = event.roomSummary.isFavorite,
            hasNewContent = event.roomSummary.hasNewContent || event.roomSummary.personChats.any { it.hasNewContent },
            isArchived = event.roomSummary.isLowPriority,
            chatIds = chatIds.toImmutableList(),
            isOneToOne = chats.any { it.info.isOneToOne },
            isBridged = chats.any { it.info.isBridged },
            isUnanswered = chats.any { it.isUnanswered(client.telemat.reminders.state.value) },
        )
        contextMenuState.value = initialState

        val rooms = chatIds.mapNotNull { client.getRoom(it) }
        if (rooms.isEmpty()) return@launch
        try {
            val isShowingContextMenuFlow = snapshotFlow { contextMenuState.value is RoomListState.ContextMenu.Shown }
                .distinctUntilChanged()

            val tagsFlow = combine(rooms.map { it.roomInfoFlow }) { infos -> infos.any { it.isFavorite } to infos.all { it.isLowPriority } }
                .distinctUntilChanged()

            tagsFlow
                .onEach { (isFavorite, isLowPriority) ->
                    contextMenuState.value = initialState.copy(isFavorite = isFavorite, isArchived = isLowPriority)
                }
                .flatMapLatest { isShowingContextMenuFlow }
                .takeWhile { isShowingContextMenu -> isShowingContextMenu }
                .collect()
        } finally {
            rooms.forEach { it.close() }
        }
    }

    private fun CoroutineScope.setRoomIsFavorite(roomId: RoomId, isFavorite: Boolean) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setIsFavorite(isFavorite)
                .onSuccess {
                    analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuFavouriteToggle)
                }
        }
    }

    private fun CoroutineScope.setRoomIsArchived(roomId: RoomId, isArchived: Boolean) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setIsLowPriority(isArchived)
        }
    }

    private fun CoroutineScope.markAsRead(roomId: RoomId) = launch {
        markRoomAsRead(roomId)
            .onSuccess {
                analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
            }
    }

    private fun CoroutineScope.markAsUnread(roomId: RoomId) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setUnreadFlag(isUnread = true)
                .onSuccess {
                    analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
                }
        }
    }
}

/** The tab of an inbox: a messenger for one of its accounts. */
private fun Inbox.tabOf(): Inbox = (this as? Inbox.Account)?.let { Inbox.Network(it.network) } ?: this
