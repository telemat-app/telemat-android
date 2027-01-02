/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Checkbox
import io.element.android.libraries.designsystem.theme.components.ListSectionHeader
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.SearchBarResultState
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.components.MatrixUserRow

/**
 * A new message, like in Telegram but on every messenger: what to search for, the messengers to pick from, then the
 * frequent people before anything is typed, or the chats, contacts and the messenger's own search matching it.
 *
 * @param onNewMatrixGroup a new group on Matrix, which is a room made by Element's own screens.
 * @param actions the other things to start, after the frequent people: a group, a room by its address...
 */
@Composable
internal fun NewMessageBody(
    state: StartChatState,
    onOpenMatrixUser: (MatrixUser) -> Unit,
    onNewMatrixGroup: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    val newMessage = state.newMessage
    newMessage.group?.let { group ->
        NewGroupBody(state = state, group = group, onNewMatrixGroup = onNewMatrixGroup, modifier = modifier)
        return
    }
    val query = state.userListState.searchQuery.text.toString().trim()
    val selected = newMessage.selected
    Column(modifier) {
        TextField(
            state = state.userListState.searchQuery,
            placeholder = when {
                selected == null -> "Name, @username or phone number"
                selected.isMatrix -> "Name or @user:server"
                selected.bridge.endsWith("whatsapp") || selected.bridge == "signal" -> "Name or phone number, with the country code"
                else -> "Name or @username"
            },
            leadingIcon = { Icon(imageVector = CompoundIcons.Search(), contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        MessengerChips(
            messengers = newMessage.messengers.toList(),
            selected = selected,
            onSelect = { state.eventSink(StartChatEvent.SelectMessenger(it)) },
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (query.isEmpty()) {
                item {
                    ActionRow(text = SAVED_MESSAGES_NAME, icon = CompoundIcons.Save(), onClick = { state.eventSink(StartChatEvent.OpenSavedMessages) })
                }
                if (newMessage.frequent.isNotEmpty()) {
                    item { ListSectionHeader(title = "Frequent", hasDivider = false) }
                    items(newMessage.frequent, key = { "frequent:" + it.key }) { person ->
                        PersonRow(person = person, onClick = { state.eventSink(StartChatEvent.OpenPerson(person)) })
                    }
                }
                item { actions() }
            } else {
                if (newMessage.matchesSavedMessages) {
                    item {
                        ActionRow(text = SAVED_MESSAGES_NAME, icon = CompoundIcons.Save(), onClick = { state.eventSink(StartChatEvent.OpenSavedMessages) })
                    }
                }
                items(newMessage.results, key = { "result:" + it.key }) { person ->
                    PersonRow(person = person, onClick = { state.eventSink(StartChatEvent.OpenPerson(person)) })
                }
                if (newMessage.isSearching) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                }
                if (newMessage.canStartWithTyped && selected != null) {
                    item {
                        ActionRow(text = "Start a chat with $query on ${selected.name}", onClick = { state.eventSink(StartChatEvent.StartWithTyped) })
                    }
                }
                // Matrix's user directory, for Matrix or every messenger.
                if (selected == null || selected.isMatrix) {
                    val matrixUsers = (state.userListState.searchResults as? SearchBarResultState.Results)?.results.orEmpty()
                    if (matrixUsers.isNotEmpty()) {
                        item { ListSectionHeader(title = "On Matrix", hasDivider = false) }
                        items(matrixUsers, key = { "matrix:" + it.matrixUser.userId.value }) { result ->
                            MatrixUserRow(
                                matrixUser = result.matrixUser,
                                modifier = Modifier.clickable { onOpenMatrixUser(result.matrixUser) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A new group on a messenger, created there by its bridge: the people to add, picked from the private chats, the
 * contacts and the messenger's search, then its name, for the messengers whose groups have one.
 */
@Composable
private fun NewGroupBody(
    state: StartChatState,
    group: NewGroupState,
    onNewMatrixGroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = group.type
    Column(modifier) {
        TextField(
            state = state.userListState.searchQuery,
            placeholder = "Add people from ${group.messenger.name}",
            leadingIcon = { Icon(imageVector = CompoundIcons.Search(), contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        MessengerChips(
            messengers = state.newMessage.messengers.toList(),
            selected = group.messenger,
            withAll = false,
            onSelect = { messenger ->
                if (messenger == null || messenger.isMatrix) onNewMatrixGroup() else state.eventSink(StartChatEvent.SelectMessenger(messenger))
            },
        )
        if (group.members.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                items(group.members, key = { "member:" + (it.roomId ?: it.key) }) { member ->
                    Chip(label = member.name + "  ×", isSelected = true, onClick = { state.eventSink(StartChatEvent.ToggleMember(member)) })
                }
            }
        }
        when {
            group.isLoadingType -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            type == null -> Text(
                text = "Groups can't be created on ${group.messenger.name} from Telemat.",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(group.candidates, key = { "candidate:" + (it.roomId ?: it.key) }) { person ->
                        val key = person.roomId ?: person.key
                        val isMember = group.members.any { (it.roomId ?: it.key) == key }
                        PersonRow(person = person, onClick = { state.eventSink(StartChatEvent.ToggleMember(person)) }) {
                            Checkbox(checked = isMember, onCheckedChange = { state.eventSink(StartChatEvent.ToggleMember(person)) })
                        }
                    }
                    if (state.newMessage.isSearching) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (type.takesName) {
                        TextField(
                            state = group.name,
                            placeholder = if (type.needsName) "Group name" else "Group name (optional)",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    group.missing?.let {
                        Text(text = it, style = ElementTheme.typography.fontBodySmRegular, color = ElementTheme.colors.textSecondary)
                    }
                    Button(
                        text = "Create on ${group.messenger.name}",
                        onClick = { state.eventSink(StartChatEvent.CreateGroup) },
                        enabled = group.missing == null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MessengerChips(
    messengers: List<Messenger>,
    selected: Messenger?,
    onSelect: (Messenger?) -> Unit,
    withAll: Boolean = true,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        if (withAll) item(key = "all") { Chip(label = "All", isSelected = selected == null, onClick = { onSelect(null) }) }
        items(messengers, key = { it.bridge }) { messenger ->
            Chip(label = messenger.name, isSelected = messenger == selected, onClick = { onSelect(messenger) })
        }
    }
}

@Composable
private fun Chip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = ElementTheme.typography.fontBodyMdMedium,
        color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.bgSubtleSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

/** Someone, or a chat, with the messenger it's on, so the same name on two messengers isn't mixed up. */
@Composable
private fun PersonRow(person: Person, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(
            avatarData = AvatarData(person.key, person.name, person.avatarUrl, AvatarSize.UserListItem),
            avatarType = if (person.detail == "Group") AvatarType.Room() else AvatarType.User,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = person.name, style = ElementTheme.typography.fontBodyLgMedium, color = ElementTheme.colors.textPrimary, maxLines = 1)
            Text(
                text = listOfNotNull(person.messenger.name, person.detail).joinToString(" · "),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 1,
            )
        }
        trailing()
    }
}

@Composable
private fun ActionRow(text: String, onClick: () -> Unit, icon: ImageVector = CompoundIcons.Plus()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(AvatarSize.UserListItem.dp)
                .clip(CircleShape)
                .background(ElementTheme.colors.bgSubtleSecondary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = ElementTheme.colors.iconPrimary)
        }
        Text(text = text, style = ElementTheme.typography.fontBodyLgMedium, color = ElementTheme.colors.textPrimary)
    }
}
