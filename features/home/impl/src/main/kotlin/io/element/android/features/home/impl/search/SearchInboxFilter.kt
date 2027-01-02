/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.people.byPerson
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxBadge
import io.element.android.features.home.impl.inbox.RoomInboxes
import io.element.android.features.home.impl.inbox.title
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * The inboxes search can be narrowed to. Search starts in the inbox open in the room list, and switching
 * inbox only filters the results already found, so nothing has to be searched again.
 *
 * @param inboxes every inbox, [Inbox.All] first.
 * @param opened the inbox open in the room list.
 */
@Immutable
data class SearchInboxes(
    val inboxes: ImmutableList<Inbox>,
    val opened: Inbox,
    val roomInboxes: RoomInboxes,
)

/** The results of [this] from rooms of [inbox], or all of them for [Inbox.All]. */
internal fun GlobalSearchResults.inInbox(inbox: Inbox, roomInboxes: RoomInboxes?): GlobalSearchResults {
    if (inbox == Inbox.All || roomInboxes == null) return this
    fun RoomId.isIn() = roomInboxes.of(this) == inbox
    return when (this) {
        is GlobalSearchResults.RoomListResults -> GlobalSearchResults.RoomListResults(results.filter { it.roomId.isIn() }.toImmutableList())
        is GlobalSearchResults.MessageSearchResults -> GlobalSearchResults.MessageSearchResults(results.filter { it.roomId.isIn() }.toImmutableList())
    }
}

/** The chats found with each person's in one row, as in the chat list: all of theirs that are [isShown], whatever their names. */
internal fun GlobalSearchResults.byPerson(
    chatsOfPeople: Map<RoomId, List<RoomListRoomSummary>>,
    isShown: (RoomId) -> Boolean,
): GlobalSearchResults = when (this) {
    is GlobalSearchResults.RoomListResults -> {
        val shownChats = chatsOfPeople.mapValues { (_, chats) -> chats.filter { isShown(it.roomId) } }
        GlobalSearchResults.RoomListResults(results.byPerson(shownChats, inTab = null, withArchived = true).toImmutableList())
    }
    is GlobalSearchResults.MessageSearchResults -> this
}

internal val GlobalSearchResults.size: Int
    get() = when (this) {
        is GlobalSearchResults.RoomListResults -> results.size
        is GlobalSearchResults.MessageSearchResults -> results.size
    }

/**
 * A row of chips, one per inbox, that tells which inbox the search looks in: the selected one is filled, and
 * when it isn't "All inboxes" it has a cross to search everywhere again.
 */
@Composable
internal fun SearchInboxSelector(
    inboxes: ImmutableList<Inbox>,
    selected: Inbox,
    onSelect: (Inbox) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        // Search opened in an inbox far along the row: show its chip.
        val index = inboxes.indexOf(selected)
        if (index > 1) listState.scrollToItem(index - 1)
    }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(inboxes, key = { it.key }) { inbox ->
            val isSelected = inbox == selected
            InboxChip(
                inbox = inbox,
                isSelected = isSelected,
                // Tapping the selected inbox again switches the filter off.
                onClick = { onSelect(if (isSelected) Inbox.All else inbox) },
            )
        }
    }
}

@Composable
private fun InboxChip(
    inbox: Inbox,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .then(
                if (isSelected) {
                    Modifier.background(ElementTheme.colors.bgActionPrimaryRest)
                } else {
                    Modifier.border(1.dp, ElementTheme.colors.borderInteractiveSecondary, shape)
                }
            )
            .clickable(onClick = onClick)
            .padding(start = if (inbox == Inbox.All) 12.dp else 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (inbox != Inbox.All) {
            InboxBadge(inbox = inbox, size = 20.dp, borderColor = Color.Transparent)
        }
        Text(
            text = if (inbox == Inbox.All) stringResource(R.string.screen_search_all_inboxes) else inbox.title(),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
            maxLines = 1,
        )
        if (isSelected && inbox != Inbox.All) {
            Icon(
                imageVector = CompoundIcons.Close(),
                contentDescription = stringResource(R.string.screen_search_all_inboxes),
                tint = ElementTheme.colors.iconOnSolidPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
