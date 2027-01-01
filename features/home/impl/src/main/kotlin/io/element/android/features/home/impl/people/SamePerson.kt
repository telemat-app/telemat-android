/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.inbox.LocalAllRoomInboxes
import io.element.android.features.home.impl.inbox.title
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.api.telemat.personNameKey
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** More would only be scrolled past; the search finds the rest. */
private const val MAX_SHOWN = 60

/** Someone who may be the one of a chat, with all their chats. */
@Immutable
data class Candidate(val name: String, val chats: ImmutableList<RoomListRoomSummary>)

/**
 * @param likely the people with the same name.
 */
@Immutable
data class SamePersonState(
    val roomId: RoomId,
    val name: String,
    val likely: ImmutableList<Candidate>,
    val others: ImmutableList<Candidate>,
)

internal fun samePersonState(
    roomId: RoomId,
    rooms: List<RoomSummary>,
    groups: Map<RoomId, List<RoomId>>,
    toRow: (RoomSummary) -> RoomListRoomSummary,
): SamePersonState? {
    val own = groups[roomId] ?: listOf(roomId)
    val chats = rooms.filter { it.info.isOneToOne }
    val ownRows = chats.filter { it.roomId in own }.map(toRow)
    val name = personName(ownRows) ?: return null
    val candidates = chats.filter { it.roomId !in own && !it.info.name.isNullOrBlank() }
        .sortedByDescending { it.latestEventTimestamp ?: 0 }
        .map(toRow)
        // Each person once, with all their chats.
        .groupBy { groups[it.roomId]?.first() ?: it.roomId }
        .values
        .map { Candidate(personName(it).orEmpty(), it.toImmutableList()) }
    val ownNames = ownRows.mapNotNull { it.name }.map(::personNameKey).filter { it.isNotEmpty() }.toSet()
    val (likely, others) = candidates.partition { candidate -> candidate.chats.any { personNameKey(it.name.orEmpty()) in ownNames } }
    return SamePersonState(roomId, name, likely.toImmutableList(), others.toImmutableList())
}

/** Puts a chat together with another one with the same person. One tap does it, and it can be undone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SamePersonDialog(
    state: SamePersonState,
    onPick: (RoomId) -> Unit,
    onDismiss: () -> Unit,
) {
    val search = rememberTextFieldState()
    val query = search.text.toString().trim()
    val groups = remember(state, query) {
        fun List<Candidate>.found() = filter { candidate -> candidate.chats.any { it.name.orEmpty().contains(query, ignoreCase = true) } }
        listOf(
            "Same name" to state.likely.found(),
            (if (state.likely.isEmpty()) null else "Other chats") to state.others.found().take(MAX_SHOWN),
        ).filter { it.second.isNotEmpty() }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    TopAppBar(titleStr = "Same person as ${state.name}", navigationIcon = { BackButton(onClick = onDismiss) })
                },
            ) { padding ->
                LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                    item(key = "search") {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Their chats share one row, with a line for each messenger that opens the chat there. The chats themselves stay apart.",
                                style = ElementTheme.typography.fontBodyMdRegular,
                                color = ElementTheme.colors.textSecondary,
                            )
                            TextField(
                                state = search,
                                placeholder = "Search people",
                                leadingIcon = {
                                    Icon(imageVector = CompoundIcons.Search(), contentDescription = null, tint = ElementTheme.colors.iconSecondary)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (groups.isEmpty()) {
                        item(key = "none") {
                            Text(
                                text = "No one found",
                                color = ElementTheme.colors.textSecondary,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    groups.forEach { (title, people) ->
                        item(key = title ?: "all") {
                            Text(
                                text = title.orEmpty(),
                                style = ElementTheme.typography.fontBodySmMedium,
                                color = ElementTheme.colors.textSecondary,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (title == null) 0.dp else 16.dp),
                            )
                        }
                        items(people, key = { it.chats.first().roomId.value }) { person ->
                            CandidateRow(person, onClick = { onPick(person.chats.first().roomId) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(person: Candidate, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val room = person.chats.first()
        Avatar(
            avatarData = room.avatarData.copy(size = AvatarSize.UserListItem),
            avatarType = AvatarType.Room(heroes = room.heroes),
        )
        Column(Modifier.weight(1f)) {
            Text(text = person.name, style = ElementTheme.typography.fontBodyLgMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val roomInboxes = LocalAllRoomInboxes.current
            if (roomInboxes != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MessengerIcons(person.chats)
                    Text(
                        text = person.chats.map { roomInboxes.of(it.roomId) }.distinct().sortedBy { it.key }.map { it.title() }.joinToString(", "),
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
