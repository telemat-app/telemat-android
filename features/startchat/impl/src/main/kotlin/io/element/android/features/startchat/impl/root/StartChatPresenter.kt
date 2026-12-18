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
import androidx.compose.foundation.text.input.rememberTextFieldState
import io.element.android.features.preferences.impl.accounts.BridgeGroupType

private const val SEARCH_DEBOUNCE_MS = 300L
private const val FREQUENT_COUNT = 12
private const val RESULTS_COUNT = 20
private const val GROUP_CANDIDATES_COUNT = 60

@Inject
class StartChatPresenter(
    presenterFactory: UserListPresenter.Factory,
    userRepository: UserRepository,
    userListDataStore: UserListDataStore,
    private val startDMAction: StartDMAction,
    private val buildMeta: BuildMeta,
    private val client: MatrixClient,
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
        // Telemat: a new group, on the selected messenger.
        var isGroup by remember { mutableStateOf(false) }
        var members by remember { mutableStateOf(emptyList<Person>()) }
        val groupName = rememberTextFieldState()
        val groupMessenger = selected?.takeIf { isGroup && !it.isMatrix }
        var isLoadingGroupType by remember { mutableStateOf(false) }
        val groupType by produceState<BridgeGroupType?>(null, groupMessenger) {
            value = null
            if (groupMessenger == null) return@produceState
            isLoadingGroupType = true
            try {
                value = people.groupType(groupMessenger)
            } finally {
                isLoadingGroupType = false
            }
        }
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

        val group = groupMessenger?.let { messenger ->
            val type = groupType
            val name = groupName.text.toString().trim()
            val candidates = (if (query.isEmpty()) chats.filter { it.detail == null } + contacts else results)
                .filter { it.participant != null && it.messenger == messenger }
                .distinctBy { it.roomId ?: it.key }
                .take(GROUP_CANDIDATES_COUNT)
            NewGroupState(
                messenger = messenger,
                type = type,
                isLoadingType = isLoadingGroupType,
                members = members.toPersistentList(),
                candidates = candidates.toPersistentList(),
                name = groupName,
                missing = when {
                    type == null -> null
                    members.size < type.minPeople -> "Pick at least ${type.minPeople} ${if (type.minPeople == 1) "person" else "people"}"
                    members.size > (type.maxPeople ?: Int.MAX_VALUE) -> "A group can have at most ${type.maxPeople} people besides you"
                    type.needsName && name.isEmpty() -> "Give the group a name"
                    else -> null
                },
            )
        }

        fun createGroup() {
            val state = group ?: return
            val type = state.type ?: return
            if (state.missing != null) return
            localCoroutineScope.launch {
                openingState.value = AsyncAction.Loading
                openingState.value = people.createGroup(state.messenger, type, members, groupName.text.toString()).fold(
                    onSuccess = { AsyncAction.Success(RoomId(it)) },
                    onFailure = { AsyncAction.Failure(it) },
                )
            }
        }

        fun open(person: Person) = localCoroutineScope.launch {
            openingState.value = AsyncAction.Loading
            openingState.value = people.open(person).fold(
                onSuccess = { AsyncAction.Success(RoomId(it)) },
                onFailure = { AsyncAction.Failure(it) },
            )
        }

        fun openSavedMessages() = localCoroutineScope.launch {
            openingState.value = AsyncAction.Loading
            openingState.value = client.openSavedMessages().fold(
                onSuccess = { AsyncAction.Success(it) },
                onFailure = { AsyncAction.Failure(it) },
            )
        }

        fun handleEvent(event: StartChatEvent) {
            when (event) {
                // A chat with oneself is the saved messages.
                is StartChatEvent.StartDM -> if (event.matrixUser.userId == client.sessionId) openSavedMessages() else localCoroutineScope.launch {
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
                is StartChatEvent.SelectMessenger -> {
                    // The people picked for a group are on its messenger.
                    if (event.messenger != selected) members = emptyList()
                    selected = event.messenger
                }
                is StartChatEvent.OpenPerson -> open(event.person)
                StartChatEvent.StartGroup -> {
                    isGroup = true
                    members = emptyList()
                    if (selected == null || selected?.isMatrix == true) selected = messengers.firstOrNull { !it.isMatrix }
                }
                StartChatEvent.EndGroup -> {
                    isGroup = false
                    members = emptyList()
                }
                is StartChatEvent.ToggleMember -> {
                    val key = event.person.roomId ?: event.person.key
                    members = if (members.any { (it.roomId ?: it.key) == key }) {
                        members.filterNot { (it.roomId ?: it.key) == key }
                    } else {
                        members + event.person
                    }
                }
                StartChatEvent.CreateGroup -> createGroup()
                StartChatEvent.OpenSavedMessages -> openSavedMessages()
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
                matchesSavedMessages = query.isNotEmpty() && (selected == null || selected?.isMatrix == true) && (
                    matchesQuery(SAVED_MESSAGES_NAME, query) ||
                        client.sessionId.value.contains(query.removePrefix("@"), ignoreCase = true)
                    ),
                opening = openingState.value,
                group = group,
            ),
            eventSink = ::handleEvent,
        )
    }
}
