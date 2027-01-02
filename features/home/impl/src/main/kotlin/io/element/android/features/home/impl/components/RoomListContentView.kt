/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.inbox.LocalInboxListHeader
import io.element.android.features.home.impl.inbox.LocalInlineSubspaces
import io.element.android.features.home.impl.inbox.SubspaceGroupRow
import io.element.android.features.home.impl.inbox.subspacePositions
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.contentType
import io.element.android.features.home.impl.filters.RoomListFilter
import io.element.android.features.home.impl.filters.RoomListFiltersEmptyStateResources
import io.element.android.features.home.impl.filters.RoomListFiltersEvent
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.filters.aRoomListFiltersState
import io.element.android.features.home.impl.filters.selection.FilterSelectionState
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.people.ScrollToShownPerson
import io.element.android.features.home.impl.people.lightUpShownPerson
import io.element.android.features.home.impl.roomlist.RoomListBanner
import io.element.android.features.home.impl.roomlist.RoomListContentState
import io.element.android.features.home.impl.roomlist.RoomListContentStatePreviewParam
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.features.home.impl.roomlist.toRoomListBanner
import io.element.android.features.home.impl.scheduled.LocalScheduledRow
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.anUnselectedSpaceFiltersState
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.utils.OnVisibleRangeChangeEffect
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsEvent
import io.element.android.libraries.matrix.ui.calm.LocalCalm
import io.element.android.libraries.push.api.battery.BatteryOptimizationEvent
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList

@Composable
fun RoomListContentView(
    contentState: RoomListContentState,
    filtersState: RoomListFiltersState,
    spaceFiltersState: SpaceFiltersState,
    lazyListState: LazyListState,
    hideInvitesAvatars: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    onCreateRoomClick: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    isShowingArchive: Boolean = false,
    selectedCommunity: String? = null,
    /** Connects the messengers, where the server has bridges. */
    onConnectClick: (() -> Unit)? = null,
) {
    when (contentState) {
        is RoomListContentState.Skeleton -> {
            SkeletonView(
                modifier = modifier,
                count = contentState.count,
                contentPadding = contentPadding,
            )
        }
        is RoomListContentState.Empty -> {
            EmptyView(
                modifier = modifier.padding(contentPadding),
                state = contentState,
                eventSink = eventSink,
                onSetUpRecoveryClick = onSetUpRecoveryClick,
                onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                onCreateRoomClick = onCreateRoomClick,
                onConnectClick = onConnectClick,
            )
        }
        is RoomListContentState.Rooms -> {
            RoomsView(
                modifier = modifier,
                state = contentState,
                hideInvitesAvatars = hideInvitesAvatars,
                filtersState = filtersState,
                spaceFiltersState = spaceFiltersState,
                eventSink = eventSink,
                onSetUpRecoveryClick = onSetUpRecoveryClick,
                onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                onRoomClick = onRoomClick,
                lazyListState = lazyListState,
                contentPadding = contentPadding,
                isShowingArchive = isShowingArchive,
                selectedCommunity = selectedCommunity,
            )
        }
    }
}

@Composable
private fun SkeletonView(
    count: Int,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        repeat(count) { index ->
            item {
                RoomSummaryPlaceholderRow()
                if (index != count - 1) {
                    HorizontalDivider(modifier = Modifier.padding(start = roomDividerStartPadding))
                }
            }
        }
    }
}

/**
 * Ref: https://www.figma.com/design/pDlJZGBsri47FNTXMnEdXB/Compound-Android-Templates?node-id=8-4656
 */
@Composable
private fun EmptyView(
    state: RoomListContentState.Empty,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onCreateRoomClick: () -> Unit,
    onConnectClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        if (LocalCalm.current.isFocused) {
            Column(modifier = Modifier.fillMaxSize()) {
                FocusBar()
                EmptyScaffold(title = null, subtitle = "No favourites here", bottomPart = {}, modifier = Modifier.weight(1f))
            }
            return@Box
        }
        if (onConnectClick != null) {
            EmptyScaffold(
                title = "Bring your chats here",
                subtitle = "Connect the messengers you use, and answer everyone from one app.",
                bottomPart = {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(text = "Connect your messengers", leadingIcon = IconSource.Vector(CompoundIcons.Link()), onClick = onConnectClick)
                    TextButton(text = "Or write to someone on Telemat", onClick = onCreateRoomClick)
                },
                modifier = Modifier.align(Alignment.Center),
            )
            // Nothing else is asked of someone new before there's a chat.
            return@Box
        }
        val text = buildString {
            append(stringResource(R.string.screen_roomlist_empty_title))
            append("\n")
            append(stringResource(R.string.screen_roomlist_empty_message))
        }
        EmptyScaffold(
            title = null,
            subtitle = text,
            bottomPart = {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    text = stringResource(CommonStrings.action_start_chat),
                    leadingIcon = IconSource.Vector(CompoundIcons.Chat()),
                    onClick = onCreateRoomClick,
                )
            },
            modifier = Modifier.align(Alignment.Center),
        )
        RoomListBannerContainer(
            banner = state.securityBannerState.toRoomListBanner(),
        ) { banner ->
            RoomListBannerView(
                banner = banner,
                onActionClick = {
                    when (banner) {
                        RoomListBanner.SetUpRecovery -> onSetUpRecoveryClick()
                        RoomListBanner.RecoveryKeyConfirmation -> onConfirmRecoveryKeyClick()
                        RoomListBanner.FullScreenIntentPermission,
                        RoomListBanner.BatteryOptimization,
                        RoomListBanner.NewNotificationSound,
                        RoomListBanner.SwipeAvatar -> Unit
                    }
                },
                onDismissClick = { eventSink(RoomListEvent.DismissBanner) },
            )
        }
    }
}

@Composable
private fun RoomsView(
    state: RoomListContentState.Rooms,
    hideInvitesAvatars: Boolean,
    filtersState: RoomListFiltersState,
    spaceFiltersState: SpaceFiltersState,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    contentPadding: PaddingValues,
    lazyListState: LazyListState,
    isShowingArchive: Boolean,
    selectedCommunity: String?,
    modifier: Modifier = Modifier,
) {
    val isSpaceFilterSelected = spaceFiltersState is SpaceFiltersState.Selected
    val hasAnyFilterSelected = filtersState.hasAnyFilterSelected || isSpaceFilterSelected
    val isNarrowed = hasAnyFilterSelected || isShowingArchive || selectedCommunity != null
    if (state.summaries.isEmpty() && isNarrowed && LocalInlineSubspaces.current?.groups.isNullOrEmpty()) {
        Column(modifier.fillMaxSize()) {
            FocusBar()
            // The accounts stay, as one of them can be why there's nothing.
            LocalInboxListHeader.current?.invoke()
            LocalScheduledRow.current?.invoke()
            EmptyViewForFilterStates(
                selectedFilters = filtersState.selectedFilters(),
                isSpaceFilterSelected = isSpaceFilterSelected,
                isShowingArchive = isShowingArchive,
                selectedCommunity = selectedCommunity,
                onShowAllClick = {
                    if (hasAnyFilterSelected || selectedCommunity != null) {
                        filtersState.eventSink(RoomListFiltersEvent.ClearSelectedFilters)
                        eventSink(RoomListEvent.SelectSubspace(null))
                    } else {
                        eventSink(RoomListEvent.ShowArchive(false))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    } else {
        RoomsViewList(
            state = state,
            hideInvitesAvatars = hideInvitesAvatars,
            eventSink = eventSink,
            onSetUpRecoveryClick = onSetUpRecoveryClick,
            onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
            onRoomClick = onRoomClick,
            contentPadding = contentPadding,
            lazyListState = lazyListState,
            modifier = modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomsViewList(
    state: RoomListContentState.Rooms,
    hideInvitesAvatars: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    contentPadding: PaddingValues,
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val banner = state.toRoomListBanner()
    // The banner slot must never be 0px high, else the LazyColumn considers that it is not visible and it is
    // removed from the composition. A new banner would then be added above the visible area of the list.
    val bannerSlotMinHeight = with(LocalDensity.current) { 1.toDp() }
    OnVisibleRangeChangeEffect(lazyListState) { visibleRange ->
        // The first item of the list is the banner slot, remove it to get the range of the rooms
        val roomsRange = (visibleRange.first - 1).coerceAtLeast(0)..<visibleRange.last
        eventSink(RoomListEvent.UpdateVisibleRange(roomsRange))
    }
    val inlineSubspaces = LocalInlineSubspaces.current
    val communities = remember(state.summaries, inlineSubspaces?.groups, state.showPinnedFavorites) {
        inlineSubspaces?.let { subspacePositions(state.summaries, it.groups, afterPinned = state.showPinnedFavorites) }.orEmpty()
    }
    ScrollToShownPerson(rooms = state.summaries, listState = lazyListState, firstIndex = 1)
    // Pull down to refresh, like in Telegram: restarts the sync.
    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { eventSink(RoomListEvent.Refresh) },
        modifier = modifier,
    ) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            // The banner slot is always the first item of the list, even when there is no banner to display,
            // so that the rooms keep the same index when a banner is added or removed. Since the rooms do not
            // have a key, this is required to keep the scroll position.
            item {
                FocusBar()
                // A messenger's accounts and the tab's subspaces, at the top of its list so they slide in with it.
                LocalInboxListHeader.current?.invoke()
                RoomListBannerContainer(
                    banner = banner,
                    modifier = Modifier.heightIn(min = bannerSlotMinHeight),
                ) { displayedBanner ->
                    RoomListBannerView(
                        banner = displayedBanner,
                        onActionClick = {
                            when (displayedBanner) {
                                RoomListBanner.SetUpRecovery -> onSetUpRecoveryClick()
                                RoomListBanner.RecoveryKeyConfirmation -> onConfirmRecoveryKeyClick()
                                RoomListBanner.FullScreenIntentPermission ->
                                    state.fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.OpenSettings)
                                RoomListBanner.BatteryOptimization ->
                                    state.batteryOptimizationState.eventSink(BatteryOptimizationEvent.RequestDisableOptimizations)
                                RoomListBanner.NewNotificationSound,
                                RoomListBanner.SwipeAvatar -> Unit
                            }
                        },
                        onDismissClick = {
                            when (displayedBanner) {
                                RoomListBanner.SetUpRecovery,
                                RoomListBanner.RecoveryKeyConfirmation -> eventSink(RoomListEvent.DismissBanner)
                                RoomListBanner.FullScreenIntentPermission ->
                                    state.fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.Dismiss)
                                RoomListBanner.BatteryOptimization -> state.batteryOptimizationState.eventSink(BatteryOptimizationEvent.Dismiss)
                                RoomListBanner.NewNotificationSound -> eventSink(RoomListEvent.DismissNewNotificationSoundBanner)
                                RoomListBanner.SwipeAvatar -> eventSink(RoomListEvent.DismissSwipeAvatarBanner)
                            }
                        },
                    )
                }
                // Kept in the banner slot, so that the rooms keep the same index in the list.
                LocalScheduledRow.current?.let { row ->
                    row()
                    HorizontalDivider(modifier = Modifier.padding(start = roomDividerStartPadding))
                }
                state.archivedChats?.takeUnless { LocalCalm.current.isFocused }?.let { archivedChats ->
                    ArchivedChatsRow(
                        summary = archivedChats,
                        onClick = { eventSink(RoomListEvent.ShowArchive(true)) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = roomDividerStartPadding))
                }
            }
            // Note: do not use a key for the LazyColumn, or the scroll will not behave as expected if a room
            // is moved to the top of the list.
            itemsIndexed(
                items = state.summaries,
                contentType = { _, room -> room.contentType() },
            ) { index, room ->
                // The tab's communities among its chats, by their newest chat, like in WhatsApp and Telegram.
                inlineSubspaces?.let { inline ->
                    communities[index]?.forEach { group ->
                        SubspaceGroupRow(group = group, onRoomClick = inline.onRoomClick, eventSink = inline.eventSink)
                    }
                }
                // Archiving is in the chat's menu: a sideways swipe goes to the next tab.
                RoomSummaryRow(
                    room = room,
                    hideInviteAvatars = hideInvitesAvatars,
                    isInviteSeen = room.displayType == RoomSummaryDisplayType.INVITE &&
                        state.seenRoomInvites.contains(room.roomId),
                    showUnreadCount = state.showUnreadCount,
                    showAllActivity = state.showAllActivity,
                    showPinned = state.showPinnedFavorites && room.isFavorite,
                    onClick = onRoomClick,
                    eventSink = eventSink,
                    modifier = Modifier.lightUpShownPerson(room),
                )
                if (index != state.summaries.lastIndex) {
                    HorizontalDivider(modifier = Modifier.padding(start = roomDividerStartPadding))
                }
            }
            // Communities older than every chat loaded so far.
            communities[state.summaries.size]?.let { groups ->
                item {
                    groups.forEach { group ->
                        SubspaceGroupRow(group = group, onRoomClick = inlineSubspaces!!.onRoomClick, eventSink = inlineSubspaces.eventSink)
                    }
                }
            }
        }
    }
}

/**
 * Displays the [banner] at the top of the room list, and animates every change: when the banner is
 * dismissed, when it is replaced by another banner, and when a banner appears.
 * The size of the slot is animated, so that the items below it are not moved abruptly.
 *
 * @param banner the banner to display, or null if there is no banner to display.
 * @param modifier the modifier to apply to the slot.
 * @param content renders the given banner.
 */
@Composable
private fun RoomListBannerContainer(
    banner: RoomListBanner?,
    modifier: Modifier = Modifier,
    content: @Composable (RoomListBanner) -> Unit,
) {
    AnimatedContent(
        targetState = banner,
        // Fill the width so that only the height is animated
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            fadeIn(tween(durationMillis = HALF_DURATION_MILLIS, delayMillis = HALF_DURATION_MILLIS)) togetherWith
                fadeOut(tween(durationMillis = HALF_DURATION_MILLIS)) using
                SizeTransform { _, _ -> tween(durationMillis = 2 * HALF_DURATION_MILLIS) }
        },
        contentAlignment = Alignment.Center,
        label = "RoomListBannerContainer",
    ) { targetBanner ->
        if (targetBanner != null) {
            content(targetBanner)
        }
    }
}

private const val HALF_DURATION_MILLIS = 150

@Composable
private fun RoomListBannerView(
    banner: RoomListBanner,
    onActionClick: () -> Unit,
    onDismissClick: () -> Unit,
) {
    when (banner) {
        RoomListBanner.SetUpRecovery -> SetUpRecoveryKeyBanner(
            onContinueClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.RecoveryKeyConfirmation -> ConfirmRecoveryKeyBanner(
            onContinueClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.FullScreenIntentPermission -> FullScreenIntentPermissionBanner(
            onActionClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.BatteryOptimization -> BatteryOptimizationBanner(
            onActionClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.NewNotificationSound -> NewNotificationSoundBanner(
            onDismissClick = onDismissClick,
        )
        RoomListBanner.SwipeAvatar -> SwipeAvatarBanner(
            onDismissClick = onDismissClick,
        )
    }
}

@Composable
private fun EmptyViewForFilterStates(
    selectedFilters: ImmutableList<RoomListFilter>,
    isSpaceFilterSelected: Boolean,
    isShowingArchive: Boolean,
    selectedCommunity: String?,
    onShowAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val emptyStateResources = RoomListFiltersEmptyStateResources.fromSelectedFilters(selectedFilters, isSpaceFilterSelected)
    // Which chats there are none of, and where.
    val title = when {
        emptyStateResources != null -> stringResource(emptyStateResources.title)
        isShowingArchive -> stringResource(R.string.screen_roomlist_empty_archive)
        else -> stringResource(R.string.screen_roomlist_empty_community)
    }
    val scope = when {
        selectedCommunity != null -> stringResource(R.string.screen_roomlist_empty_in, selectedCommunity)
        isShowingArchive && emptyStateResources != null -> stringResource(R.string.screen_roomlist_empty_in_archive)
        else -> null
    }
    val showAll = when {
        emptyStateResources == null && selectedCommunity == null -> R.string.screen_roomlist_empty_back_to_chats
        isShowingArchive -> R.string.screen_roomlist_empty_show_all_archived
        else -> R.string.screen_roomlist_empty_show_all
    }
    EmptyScaffold(
        title = title,
        subtitle = scope,
        modifier = modifier,
        bottomPart = {
            Spacer(modifier = Modifier.height(16.dp))
            TextButton(text = stringResource(showAll), onClick = onShowAllClick)
            // Keep a spacer so that the content is not too low on the screen
            Spacer(modifier = Modifier.height(32.dp))
        }
    )
}

@Composable
private fun EmptyScaffold(
    title: String?,
    subtitle: String?,
    modifier: Modifier = Modifier,
    bottomPart: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.padding(horizontal = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (title != null) {
            Text(
                text = title,
                style = ElementTheme.typography.fontHeadingMdBold,
                color = ElementTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = ElementTheme.typography.fontBodyLgRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        bottomPart()
    }
}

@PreviewsDayNight
@Composable
internal fun RoomListContentViewPreview(@PreviewParameter(RoomListContentStatePreviewParam::class) state: RoomListContentState) = ElementPreview {
    RoomListContentView(
        contentState = state,
        filtersState = aRoomListFiltersState(
            filterSelectionStates = RoomListFilter.entries.map {
                FilterSelectionState(
                    filter = it,
                    isSelected = true
                )
            }
        ),
        spaceFiltersState = anUnselectedSpaceFiltersState(),
        hideInvitesAvatars = false,
        eventSink = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onRoomClick = {},
        onCreateRoomClick = {},
        lazyListState = rememberLazyListState(),
        contentPadding = PaddingValues(0.dp),
    )
}
