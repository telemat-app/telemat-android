/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.zacsweers.metro.Inject
import io.element.android.features.startchat.api.StartDMAction
import io.element.android.features.startchat.impl.userlist.SelectionMode
import io.element.android.features.startchat.impl.userlist.UserListDataStore
import io.element.android.features.startchat.impl.userlist.UserListPresenter
import io.element.android.features.startchat.impl.userlist.UserListPresenterArgs
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.usersearch.api.UserRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.sessionstorage.api.SessionStore

private const val SEARCH_DEBOUNCE_MS = 300L
private const val FREQUENT_COUNT = 12
private const val RESULTS_COUNT = 20

@Inject
class StartChatPresenter(
    presenterFactory: UserListPresenter.Factory,
    userRepository: UserRepository,
    userListDataStore: UserListDataStore,
    private val startDMAction: StartDMAction,
    private val buildMeta: BuildMeta,
    client: MatrixClient,
    sessionStore: SessionStore,
    homeserverTokens: HomeserverTokens,
) : Presenter<StartChatState> {
    private val people = MessengerPeople(client, sessionStore, homeserverTokens)

    private val presenter = presenterFactory.create(
        UserListPresenterArgs(
            selectionMode = SelectionMode.Single,
        ),
        userRepository,
        userListDataStore,
    )

    @Composable
    override fun present(): StartChatState {
        val userListState = presenter.present()

        val localCoroutineScope = rememberCoroutineScope()
        val startDmActionState: MutableState<AsyncAction<RoomId>> = remember { mutableStateOf(AsyncAction.Uninitialized) }

        // Telemat: the people of a new message on every messenger.
        val messengers by produceState(persistentListOf(Messenger.Matrix)) { value = people.messengers().toPersistentList() }
        var selected by remember { mutableStateOf<Messenger?>(null) }
        val chats by remember { people.chatsFlow }.collectAsState(emptyList())
        val query = userListState.searchQuery.text.toString().trim()
        val contacts by produceState(emptyList<Person>(), selected) {
            value = selected?.takeIf { !it.isMatrix }?.let { people.contacts(it) }.orEmpty()
        }
        var isSearching by remember { mutableStateOf(false) }
        val searched by produceState(emptyList<Person>(), selected, query) {
            val messenger = selected
            value = emptyList()
            if (messenger == null || messenger.isMatrix || query.length < 2) return@produceState
            isSearching = true
            try {
                delay(SEARCH_DEBOUNCE_MS)
                value = people.search(messenger, query)
            } finally {
                isSearching = false
            }
        }
        val openingState: MutableState<AsyncAction<RoomId>> = remember { mutableStateOf(AsyncAction.Uninitialized) }
        val inMessenger = { person: Person -> selected == null || person.messenger == selected }
        val frequent = chats.filter { it.detail == null && inMessenger(it) }.take(FREQUENT_COUNT)
        val results = if (query.isEmpty()) {
            persistentListOf()
        } else {
            val matchingChats = chats.filter { inMessenger(it) && matchesQuery(it.name, query) }.take(RESULTS_COUNT)
            val known = matchingChats.mapNotNull { it.roomId }.toSet()
            val fromMessenger = (contacts.filter { matchesQuery(it.name, query) || it.detail?.let { d -> matchesQuery(d, query) } == true } + searched)
                .distinctBy { it.key }
                .filter { it.roomId == null || it.roomId !in known }
            (matchingChats + fromMessenger).toPersistentList()
        }

        fun open(person: Person) = localCoroutineScope.launch {
            openingState.value = AsyncAction.Loading
            openingState.value = people.open(person).fold(
                onSuccess = { AsyncAction.Success(RoomId(it)) },
                onFailure = { AsyncAction.Failure(it) },
            )
        }

        fun handleEvent(event: StartChatEvent) {
            when (event) {
                is StartChatEvent.StartDM -> localCoroutineScope.launch {
                    startDMAction.execute(
                        matrixUser = event.matrixUser,
                        createIfDmDoesNotExist = startDmActionState.value is AsyncAction.Confirming,
                        actionState = startDmActionState,
                    )
                }
                StartChatEvent.CancelStartDM -> {
                    startDmActionState.value = AsyncAction.Uninitialized
                    openingState.value = AsyncAction.Uninitialized
                }
                is StartChatEvent.SelectMessenger -> selected = event.messenger
                is StartChatEvent.OpenPerson -> open(event.person)
                StartChatEvent.StartWithTyped -> selected?.let { messenger ->
                    open(Person(key = query, name = query, detail = null, avatarUrl = null, messenger = messenger, identifier = query))
                }
            }
        }

        return StartChatState(
            applicationName = buildMeta.applicationName,
            userListState = userListState,
            startDmAction = startDmActionState.value,
            newMessage = NewMessageState(
                messengers = messengers,
                selected = selected,
                frequent = frequent.toPersistentList(),
                results = results,
                isSearching = isSearching,
                canStartWithTyped = query.isNotEmpty() && selected?.isMatrix == false,
                opening = openingState.value,
            ),
            eventSink = ::handleEvent,
        )
    }
}
