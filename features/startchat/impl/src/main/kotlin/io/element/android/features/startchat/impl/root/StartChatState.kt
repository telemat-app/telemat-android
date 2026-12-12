/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import io.element.android.features.startchat.impl.userlist.UserListState
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class StartChatState(
    val applicationName: String,
    val userListState: UserListState,
    val startDmAction: AsyncAction<RoomId>,
    val newMessage: NewMessageState = NewMessageState(),
    val eventSink: (StartChatEvent) -> Unit,
)

/**
 * The people of a new message, on every messenger.
 *
 * @param selected the messenger to write on, or null for all of them.
 * @param frequent the recent private chats, shown before anything is typed.
 * @param results the chats, contacts and the messenger's search matching what's typed.
 * @param canStartWithTyped whether what's typed can start a chat on the selected messenger, as a phone number or username.
 * @param opening the chat being opened or started on a messenger.
 */
data class NewMessageState(
    val messengers: ImmutableList<Messenger> = persistentListOf(Messenger.Matrix),
    val selected: Messenger? = null,
    val frequent: ImmutableList<Person> = persistentListOf(),
    val results: ImmutableList<Person> = persistentListOf(),
    val isSearching: Boolean = false,
    val canStartWithTyped: Boolean = false,
    val opening: AsyncAction<RoomId> = AsyncAction.Uninitialized,
)
