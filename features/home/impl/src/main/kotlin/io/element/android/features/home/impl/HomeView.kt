/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FabPosition
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.element.android.libraries.matrix.ui.wallpaper.WallpaperSheet
import io.element.android.libraries.matrix.ui.wallpaper.OrnamentPatch
import io.element.android.libraries.matrix.ui.names.ChatNameSheet
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.components.FiltersButton
import io.element.android.features.home.impl.components.HomeTopBar
import io.element.android.features.home.impl.components.LocalEndFocus
import io.element.android.features.home.impl.components.MultiAccountAnnouncementBottomSheet
import io.element.android.features.home.impl.components.RoomListContentView
import io.element.android.features.home.impl.components.RoomListMenuAction
import io.element.android.features.home.impl.components.LaterRow
import io.element.android.features.home.impl.filters.RoomListFiltersView
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxAccounts
import io.element.android.features.home.impl.inbox.InboxPage
import io.element.android.features.home.impl.inbox.InboxSwipe
import io.element.android.features.home.impl.inbox.InlineSubspaces
import io.element.android.features.home.impl.inbox.LocalAllRoomInboxes
import io.element.android.features.home.impl.inbox.LocalInboxListHeader
import io.element.android.features.home.impl.inbox.LocalInlineSubspaces
import io.element.android.features.home.impl.inbox.LocalRoomInboxes
import io.element.android.features.home.impl.inbox.SubspaceFilters
import io.element.android.features.home.impl.inbox.title
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.people.LocalShownPerson
import io.element.android.features.home.impl.people.SamePersonDialog
import io.element.android.features.home.impl.roomlist.RoomListContentState
import io.element.android.features.home.impl.roomlist.RoomListContextMenu
import io.element.android.features.home.impl.roomlist.RoomListDeclineInviteMenu
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.features.home.impl.roomlist.RoomListState
import io.element.android.features.home.impl.scheduled.LocalScheduledRow
import io.element.android.features.home.impl.search.GlobalSearchEvent
import io.element.android.features.home.impl.search.GlobalSearchView
import io.element.android.features.home.impl.search.RoomListSearchView
import io.element.android.features.home.impl.search.SearchInboxes
import io.element.android.features.home.impl.spacefilters.SpaceFiltersEvent
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersView
import io.element.android.features.home.impl.spaces.HomeSpacesView
import io.element.android.features.home.impl.update.UpdateAppButton
import io.element.android.features.home.impl.update.WhatsNewBottomSheet
import io.element.android.features.preferences.impl.accounts.AccountsDialog
import io.element.android.libraries.androidutils.throttler.FirstThrottler
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.FloatingActionButton
import io.element.android.libraries.designsystem.theme.components.HorizontalFloatingToolbar
import io.element.android.libraries.designsystem.theme.components.HorizontalFloatingToolbarItem
import io.element.android.libraries.designsystem.theme.components.HorizontalFloatingToolbarSeparator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

@Composable
fun HomeView(
    homeState: HomeState,
    onRoomClick: (RoomId, EventId?) -> Unit,
    onSettingsClick: () -> Unit,
    onAddAccountClick: () -> Unit,
    onSwitchToAccount: (SessionId) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onStartChatClick: () -> Unit,
    onCreateSpaceClick: () -> Unit,
    onRoomSettingsClick: (roomId: RoomId) -> Unit,
    onViewAnonymouslyClick: (roomId: RoomId) -> Unit,
    onMenuActionClick: (RoomListMenuAction) -> Unit,
    onReportRoomClick: (roomId: RoomId) -> Unit,
    onDeclineInviteAndBlockUser: (roomSummary: RoomListRoomSummary) -> Unit,
    acceptDeclineInviteView: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leaveRoomView: @Composable () -> Unit,
) {
    val state: RoomListState = homeState.roomListState
    val coroutineScope = rememberCoroutineScope()
    val firstThrottler = remember { FirstThrottler(300, coroutineScope) }
    var namedChat by remember { mutableStateOf<RoomListState.ContextMenu.Shown?>(null) }
    var backgroundOf by remember { mutableStateOf<List<RoomId>?>(null) }
    // The chat opened from the search is the one to see once back in the list.
    var openedFromSearch by rememberSaveable { mutableStateOf<String?>(null) }
    val isSearching = state.globalSearchState.isSearchActive
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isSearching) {
        // Not while it's opening, when the search is still there.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val roomId = openedFromSearch
            if (roomId != null && !isSearching) {
                openedFromSearch = null
                state.eventSink(RoomListEvent.ShowInList(RoomId(roomId)))
            }
        }
    }
    Box(modifier) {
        if (state.contextMenu is RoomListState.ContextMenu.Shown) {
            RoomListContextMenu(
                contextMenu = state.contextMenu,
                canReportRoom = state.canReportRoom,
                eventSink = state.eventSink,
                onRoomSettingsClick = onRoomSettingsClick,
                onViewAnonymouslyClick = { roomId -> if (firstThrottler.canHandle()) onViewAnonymouslyClick(roomId) },
                onReportRoomClick = onReportRoomClick,
                onNameClick = { namedChat = it },
                onBackgroundClick = { backgroundOf = it.chatIds },
            )
        }
        val settings = state.accountSettings
        namedChat?.let { chat ->
            ChatNameSheet(
                name = chat.roomName.orEmpty(),
                isOwn = settings != null && chat.chatIds.any { it in settings.flow.collectAsState().value.chatNames },
                isPerson = chat.isOneToOne,
                onSave = { name ->
                    namedChat = null
                    state.eventSink(RoomListEvent.SetChatName(chat.chatIds, name))
                },
                onDismiss = { namedChat = null },
            )
        }
        backgroundOf?.let { chats ->
            if (settings != null) WallpaperSheet(settings = settings, chats = chats, onDismiss = { backgroundOf = null })
        }
        if (state.declineInviteMenu is RoomListState.DeclineInviteMenu.Shown) {
            RoomListDeclineInviteMenu(
                menu = state.declineInviteMenu,
                canReportRoom = state.canReportRoom,
                eventSink = state.eventSink,
                onDeclineAndBlockClick = onDeclineInviteAndBlockUser,
            )
        }

        val whatsNew = homeState.appUpdates.whatsNew
        if (whatsNew != null && !homeState.showMultiAccountAnnouncement) {
            WhatsNewBottomSheet(
                release = whatsNew,
                onDismiss = { homeState.eventSink(HomeEvent.DismissWhatsNew) },
            )
        }

        if (homeState.showMultiAccountAnnouncement) {
            MultiAccountAnnouncementBottomSheet(
                onDismiss = { homeState.eventSink(HomeEvent.DismissMultiAccountAnnouncement) },
                onAddAccountClick = { if (firstThrottler.canHandle()) onAddAccountClick() },
            )
        }

        leaveRoomView()

        CompositionLocalProvider(
            LocalAllRoomInboxes provides state.inboxState?.roomInboxes,
            LocalShownPerson provides state.shownPerson,
        ) {
            HomeScaffold(
                state = homeState,
                onSetUpRecoveryClick = onSetUpRecoveryClick,
                onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                onRoomClick = { roomId -> if (firstThrottler.canHandle()) onRoomClick(roomId, null) },
                onOpenSettings = { if (firstThrottler.canHandle()) onSettingsClick() },
                onStartChatClick = { if (firstThrottler.canHandle()) onStartChatClick() },
                onCreateSpaceClick = { if (firstThrottler.canHandle()) onCreateSpaceClick() },
                onMenuActionClick = onMenuActionClick,
                onSwitchToAccount = onSwitchToAccount,
            )
        }

        // Search starts in the open inbox and can switch to any other: the badges tell the chats with the same name apart.
        CompositionLocalProvider(
            LocalRoomInboxes provides state.inboxState?.roomInboxes,
            LocalAllRoomInboxes provides state.inboxState?.roomInboxes,
        ) {
        if (state.globalSearchState.isEnabled) {
            GlobalSearchView(
                state = state.globalSearchState,
                inboxes = state.inboxState?.let { inboxState ->
                    inboxState.roomInboxes?.let { roomInboxes ->
                        SearchInboxes(
                            inboxes = inboxState.inboxes.map { it.inbox }.toImmutableList(),
                            opened = inboxState.selected,
                            roomInboxes = roomInboxes,
                        )
                    }
                },
                chatsOfPeople = state.chatsOfPeople,
                onShowInList = { roomId -> state.eventSink(RoomListEvent.ShowInList(roomId)) },
                onSelectSearchResult = { roomId, eventId ->
                    if (firstThrottler.canHandle()) {
                        openedFromSearch = roomId.value
                        onRoomClick(roomId, eventId)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .background(ElementTheme.colors.bgCanvasDefault),
            )
        } else {
            // This overlaid view will only be visible when state.displaySearchResults is true
            RoomListSearchView(
                state = state.searchState,
                eventSink = state.eventSink,
                hideInvitesAvatars = state.hideInvitesAvatars,
                onRoomClick = { roomId -> if (firstThrottler.canHandle()) onRoomClick(roomId, null) },
                modifier = Modifier
                    .fillMaxSize()
                    .background(ElementTheme.colors.bgCanvasDefault)
            )
        }
        }

        acceptDeclineInviteView()
    }
}

@Composable
private fun HomeScaffold(
    state: HomeState,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomId) -> Unit,
    onOpenSettings: () -> Unit,
    onStartChatClick: () -> Unit,
    onCreateSpaceClick: () -> Unit,
    onMenuActionClick: (RoomListMenuAction) -> Unit,
    onSwitchToAccount: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The row of a person with several chats opens the newest, and its lines each one.
    fun onRoomClick(room: RoomListRoomSummary) = onRoomClick(room.roomId)
    state.roomListState.samePerson?.let { samePerson ->
        SamePersonDialog(
            state = samePerson,
            onDone = { chats -> state.roomListState.eventSink(RoomListEvent.SetPersonChats(samePerson.roomId, chats)) },
            onDismiss = { state.roomListState.eventSink(RoomListEvent.HideSamePerson) },
        )
    }

    val roomListAccess = state.roomListState.bridgeAccounts.access
    var showAccounts by rememberSaveable { mutableStateOf(false) }
    if (showAccounts && roomListAccess != null) {
        AccountsDialog(access = roomListAccess, onDismiss = {
            showAccounts = false
            state.roomListState.eventSink(RoomListEvent.RefreshAccounts)
        })
    }

    val appBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(appBarState)
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    val roomListState: RoomListState = state.roomListState

    BackHandler(enabled = state.isBackHandlerEnabled) {
        if (state.currentHomeNavigationBarItem != HomeNavigationBarItem.Chats) {
            state.eventSink(HomeEvent.SelectHomeNavigationBarItem(HomeNavigationBarItem.Chats))
        } else if (roomListState.isShowingArchive) {
            roomListState.eventSink(RoomListEvent.ShowArchive(false))
        } else {
            val spaceFiltersState = state.roomListState.spaceFiltersState
            if (spaceFiltersState is SpaceFiltersState.Selected) {
                spaceFiltersState.eventSink(SpaceFiltersEvent.Selected.ClearSelection)
            }
        }
    }

    // The Spaces screen has no way in anymore: one left open in an older version goes back to the chats.
    LaunchedEffect(state.currentHomeNavigationBarItem) {
        if (state.currentHomeNavigationBarItem != HomeNavigationBarItem.Chats) {
            state.eventSink(HomeEvent.SelectHomeNavigationBarItem(HomeNavigationBarItem.Chats))
        }
    }
    val roomsLazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val spacesLazyListState = rememberLazyListState()

    Scaffold(
        modifier = modifier,
        topBar = {
            if (state.currentHomeNavigationBarItem == HomeNavigationBarItem.Chats && roomListState.isShowingArchive) {
                Column {
                    var showFilters by rememberSaveable { mutableStateOf(false) }
                    val isFiltering = roomListState.filtersState.hasAnyFilterSelected || roomListState.inboxState?.selectedSubspaceId != null
                    val tab = roomListState.inboxState?.let { inboxState -> inboxState.inboxes.find { it.inbox == inboxState.selectedTab } }
                    TopAppBar(
                        // Whose archive it is, as the tabs aren't there.
                        titleStr = stringResource(R.string.screen_roomlist_archived_chats) +
                            tab?.takeIf { it.inbox != Inbox.All }?.let { " · " + (it.label ?: it.inbox.title()) }.orEmpty(),
                        navigationIcon = {
                            BackButton(onClick = { roomListState.eventSink(RoomListEvent.ShowArchive(false)) })
                        },
                        actions = { FiltersButton(isFiltering = isFiltering, onClick = { showFilters = !showFilters }) },
                    )
                    // The same filters as outside the archive, and the communities with archived chats.
                    if (showFilters || isFiltering) {
                        RoomListFiltersView(state = roomListState.filtersState, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    roomListState.inboxState?.takeIf { it.subspaces.isNotEmpty() && (showFilters || isFiltering) }?.let { inboxState ->
                        SubspaceFilters(
                            state = inboxState,
                            onSelectSubspace = { roomId -> roomListState.eventSink(RoomListEvent.SelectSubspace(roomId)) },
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            } else Box {
                roomListState.accountSettings?.let { OrnamentPatch(settings = it, modifier = Modifier.matchParentSize()) }
                HomeTopBar(
                selectedNavigationItem = state.currentHomeNavigationBarItem,
                currentUserAndNeighbors = state.currentUserAndNeighbors,
                showAvatarIndicator = state.showAvatarIndicator,
                areSearchResultsDisplayed = if (roomListState.globalSearchState.isEnabled) {
                    roomListState.globalSearchState.isSearchActive
                } else {
                    roomListState.searchState.isSearchActive
                },
                onToggleSearch = {
                    if (roomListState.globalSearchState.isEnabled) {
                        roomListState.globalSearchState.eventSink(GlobalSearchEvent.ToggleSearchVisibility)
                    } else {
                        roomListState.eventSink(RoomListEvent.ToggleSearchResults)
                    }
                },
                onMenuActionClick = onMenuActionClick,
                onOpenSettings = onOpenSettings,
                onAccountSwitch = { sessionId ->
                    // The user has switched account by swiping their avatar, so they know the gesture.
                    state.eventSink(HomeEvent.DismissSwipeAvatarAnnouncement)
                    onSwitchToAccount(sessionId)
                },
                scrollBehavior = scrollBehavior,
                displayFilters = state.displayRoomListFilters,
                filtersState = roomListState.filtersState,
                spaceFiltersState = roomListState.spaceFiltersState,
                canReportBug = state.canReportBug,
                inboxState = roomListState.inboxState,
                areInboxesLoading = roomListState.areInboxesLoading,
                syncStatus = roomListState.syncStatus,
                onSelectInbox = { inbox ->
                    // The open tab again: to the top of its chats, like in Telegram.
                    if (inbox == roomListState.inboxState?.selected) {
                        coroutineScope.launch { roomsLazyListState.scrollUp() }
                    } else {
                        roomListState.eventSink(RoomListEvent.SelectInbox(inbox))
                    }
                },
                onOpenAccounts = { showAccounts = true }.takeIf { roomListAccess != null },
                onCreateSpaceClick = onCreateSpaceClick,
                onSelectSubspace = { roomId -> roomListState.eventSink(RoomListEvent.SelectSubspace(roomId)) },
                )
            }
        },
        floatingActionButton = {
            // The spaces are tabs, listed in full from the end of the tab row, so there's no Chats/Spaces bar: only the
            // button for a new chat.
            Column(
                horizontalAlignment = Alignment.End,
                // The Scaffold uses top-only insets so the content can go edge-to-edge behind the navigation bar.
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                val availableUpdate = state.appUpdates.available
                if (availableUpdate != null) {
                    UpdateAppButton(
                        release = availableUpdate,
                        install = state.appInstall,
                        onInstall = { state.eventSink(HomeEvent.InstallUpdate) },
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                val isScrolledDown by remember {
                    derivedStateOf { roomsLazyListState.firstVisibleItemIndex > SCROLL_TO_TOP_MIN_INDEX }
                }
                AnimatedVisibility(
                    visible = isScrolledDown && state.currentHomeNavigationBarItem == HomeNavigationBarItem.Chats,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    ScrollToTopButton(
                        onClick = {
                            coroutineScope.launch {
                                roomsLazyListState.scrollUp()
                                scrollBehavior.state.heightOffset = 0f
                            }
                        },
                        // Centered on the button below.
                        modifier = Modifier.padding(end = 8.dp, bottom = 12.dp),
                    )
                }
                HomeFloatingActionButton(onStartChatClick, CommonStrings.action_create_room)
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        contentWindowInsets = scaffoldScrollableContentInsets,
        content = { padding ->
            val outerPadding = PaddingValues(
                start = padding.calculateStartPadding(LocalLayoutDirection.current),
                end = padding.calculateEndPadding(LocalLayoutDirection.current),
                // Remove these two lines once https://issuetracker.google.com/issues/436432313 has been fixed
                bottom = padding.calculateBottomPadding(),
                top = padding.calculateTopPadding()
            )
            val contentPadding = PaddingValues(
                bottom = 96.dp,
            )
            // The nested scroll connection is set on the content and not on the Scaffold, else the top bar would
            // consume the scroll events of its own content.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
            ) {
                when (state.currentHomeNavigationBarItem) {
                    HomeNavigationBarItem.Chats -> CompositionLocalProvider(
                        // In an inbox's own tab every chat is from that inbox: the badges only help in "All".
                        LocalRoomInboxes provides roomListState.inboxState?.takeIf { it.selected == Inbox.All || it.accounts.isNotEmpty() }?.roomInboxes,
                        // A messenger with several accounts, like two Instagram profiles: all of them, or one.
                        LocalInboxListHeader provides roomListState.inboxState
                            ?.takeIf { it.accounts.isNotEmpty() }
                            ?.let { inboxState ->
                                {
                                    InboxAccounts(
                                        state = inboxState,
                                        onSelectInbox = { inbox -> roomListState.eventSink(RoomListEvent.SelectInbox(inbox)) },
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                            },
                        LocalEndFocus provides state.onEndFocus,
                        LocalScheduledRow provides state.later
                            ?.takeIf { !roomListState.isShowingArchive }
                            ?.let { later ->
                                { LaterRow(summary = later, onClick = { onMenuActionClick(RoomListMenuAction.ScheduledMessages) }) }
                            },
                        // The tab's communities among its chats, each unfolding to its own; not when filtered, as the list
                        // then has their chats itself.
                        LocalInlineSubspaces provides roomListState.inboxState
                            ?.takeIf { it.subspaces.isNotEmpty() && it.selectedSubspaceId == null && !roomListState.filtersState.hasAnyFilterSelected }
                            ?.let { InlineSubspaces(it.subspaces, ::onRoomClick, roomListState.eventSink) },
                    ) {
                        InboxSwipe(
                            inboxState = roomListState.inboxState?.takeIf { !roomListState.isShowingArchive },
                            currentPage = (roomListState.contentState as? RoomListContentState.Rooms)?.let { rooms ->
                                InboxPage(
                                    rooms = rooms.summaries,
                                    archivedChats = rooms.archivedChats,
                                    accounts = roomListState.inboxState?.accounts.orEmpty().toImmutableList(),
                                    subspaces = roomListState.inboxState?.subspaces.orEmpty().toImmutableList(),
                                )
                            },
                            contentPadding = lazyColumnContentPadding,
                            onSelectInbox = { inbox -> roomListState.eventSink(RoomListEvent.SelectInbox(inbox)) },
                            scrollToTop = {
                                roomsLazyListState.scrollToItem(0)
                                scrollBehavior.state.heightOffset = 0f
                            },
                            modifier = Modifier
                                .padding(outerPadding)
                                .consumeWindowInsets(outerPadding)
                        ) {
                            RoomListContentView(
                                contentState = roomListState.contentState,
                                filtersState = roomListState.filtersState,
                                spaceFiltersState = roomListState.spaceFiltersState,
                                lazyListState = roomsLazyListState,
                                hideInvitesAvatars = roomListState.hideInvitesAvatars,
                                eventSink = roomListState.eventSink,
                                onSetUpRecoveryClick = onSetUpRecoveryClick,
                                onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                                onRoomClick = ::onRoomClick,
                                onCreateRoomClick = onStartChatClick,
                                contentPadding = lazyColumnContentPadding + contentPadding,
                                isShowingArchive = roomListState.isShowingArchive,
                                selectedCommunity = roomListState.inboxState
                                    ?.let { inboxState -> inboxState.subspaces.find { it.roomId == inboxState.selectedSubspaceId } }
                                    ?.name,
                                onConnectClick = { showAccounts = true }.takeIf { roomListAccess != null },
                            )
                        }
                        SpaceFiltersView(roomListState.spaceFiltersState)
                    }
                    HomeNavigationBarItem.Spaces -> {
                        HomeSpacesView(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(outerPadding)
                                .consumeWindowInsets(outerPadding),
                            contentPadding = lazyColumnContentPadding + contentPadding,
                            state = state.homeSpacesState,
                            lazyListState = spacesLazyListState,
                            onSpaceClick = { spaceId ->
                                onRoomClick(spaceId)
                            },
                            onCreateSpaceClick = onCreateSpaceClick,
                            // TODO use actual callbacks for this
                            onExploreClick = {},
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    )
}

@Composable
private fun ScrollToTopButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SmallFloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = ElementTheme.colors.bgCanvasDefault,
        contentColor = ElementTheme.colors.iconSecondary,
        modifier = modifier,
    ) {
        Icon(
            imageVector = CompoundIcons.ChevronUp(),
            contentDescription = stringResource(R.string.screen_roomlist_a11y_scroll_to_top),
        )
    }
}

@Composable
private fun HomeFloatingActionButton(
    onClick: () -> Unit,
    contentDescription: Int,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = CompoundIcons.Compose(),
            contentDescription = stringResource(id = contentDescription),
        )
    }
}

/** About a screen of chats. */
private const val SCROLL_TO_TOP_MIN_INDEX = 10

internal fun RoomListRoomSummary.contentType() = if (personChats.isEmpty()) displayType.ordinal else -personChats.size

@PreviewsDayNight
@Composable
internal fun HomeViewPreview(@PreviewParameter(HomeStatePreviewParam::class) state: HomeState) = ElementPreview {
    HomeView(
        homeState = state,
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onViewAnonymouslyClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {}
    )
}

@Preview
@Composable
internal fun HomeViewA11yPreview() = ElementPreview {
    HomeView(
        homeState = aHomeState(),
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onViewAnonymouslyClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {}
    )
}

private suspend fun LazyListState.scrollUp() {
    // From far down, only the last screen is animated.
    if (firstVisibleItemIndex > SCROLL_TO_TOP_MIN_INDEX) scrollToItem(SCROLL_TO_TOP_MIN_INDEX)
    animateScrollToItem(0)
}
