/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import androidx.compose.runtime.Immutable
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.features.preferences.impl.accounts.BridgeApi
import io.element.android.features.preferences.impl.accounts.BridgeContact
import io.element.android.features.preferences.impl.accounts.BridgeGroupType
import io.element.android.features.preferences.impl.accounts.NETWORKS
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.Normalizer

// The bridges' bots, which create the rooms of the chats they bridge, e.g. @whatsappbot:server.
private val BRIDGE_BOT = Regex("^@(telegram|whatsapp|signal|instagram|messenger)bot:")

// Any bridge's bot, which is in the rooms of its chats too.
private val ANY_BRIDGE_BOT = Regex("^@[a-z]+bot:")

/** The messenger to write on: one the user has an account on, by its bridge, or Matrix itself. */
@Immutable
data class Messenger(val bridge: String, val name: String) {
    val isMatrix get() = bridge == MATRIX

    companion object {
        const val MATRIX = "matrix"
        val Matrix = Messenger(MATRIX, "Matrix")
    }
}

/**
 * Someone to write to, or a chat to go back to.
 *
 * @param roomId the chat, when there's one already; else the bridge starts one with [identifier].
 * @param participant who they are to the bridge, to add them to a new group: their ID on the messenger, or their
 *   Matrix user of the bridge; null for a group or someone not on a messenger.
 */
@Immutable
data class Person(
    val key: String,
    val name: String,
    val detail: String?,
    val avatarUrl: String?,
    val messenger: Messenger,
    val roomId: String? = null,
    val identifier: String? = null,
    val participant: String? = null,
)

/**
 * The people of a new message, on every messenger: the recent private chats, the messengers' contacts and searches,
 * through the bridges, and starting a chat by a phone number or username.
 */
class MessengerPeople(
    private val client: MatrixClient,
    private val sessionStore: SessionStore,
    private val homeserverTokens: HomeserverTokens,
) {
    private suspend fun api(): BridgeApi? =
        sessionStore.getSession(client.sessionId.value)?.let { BridgeApi(BridgeAccess(it.homeserverUrl, client.sessionId, homeserverTokens)) }

    /** The messengers the user has an account on, then Matrix. */
    suspend fun messengers(): List<Messenger> = coroutineScope {
        val api = api() ?: return@coroutineScope listOf(Messenger.Matrix)
        NETWORKS.map { (bridge, name) ->
            async { Messenger(bridge, name).takeIf { runCatching { api.logins(bridge) }.getOrNull().orEmpty().isNotEmpty() } }
        }.awaitAll().filterNotNull() + Messenger.Matrix
    }

    /** The user's chats, most recent first, each with its messenger. */
    val chatsFlow: Flow<List<Person>> = client.roomListService.allRooms.summaries.map { rooms ->
        rooms.filter { !it.info.isSpace }.map { it.toPerson() }
    }

    /** The messenger's contacts, for the bridges that list them. */
    suspend fun contacts(messenger: Messenger): List<Person> =
        runCatching { api()?.contacts(messenger.bridge).orEmpty() }.getOrDefault(emptyList()).map { it.toPerson(messenger) }

    /** The messenger's own search, for the bridges that have one. */
    suspend fun search(messenger: Messenger, query: String): List<Person> =
        runCatching { api()?.searchUsers(messenger.bridge, query).orEmpty() }.getOrDefault(emptyList()).map { it.toPerson(messenger) }

    /** The room of the chat with [person], started on their messenger when there's none yet. */
    suspend fun open(person: Person): Result<String> = runCatching {
        person.roomId ?: requireNotNull(api()?.createDm(person.messenger.bridge, requireNotNull(person.identifier))) {
            "The chat couldn't be started"
        }
    }

    /** The kind of group the messenger can create, or null when it can't. */
    suspend fun groupType(messenger: Messenger): BridgeGroupType? =
        runCatching { api()?.groupType(messenger.bridge) }.getOrNull()

    /** Creates a group on the messenger with [members]: the room of the group. */
    suspend fun createGroup(messenger: Messenger, type: BridgeGroupType, members: List<Person>, name: String): Result<String> = runCatching {
        val api = requireNotNull(api()) { "The group couldn't be created" }
        api.createGroup(messenger.bridge, type.type, members.mapNotNull { it.participant }, name.trim().takeIf { type.takesName })
    }

    private fun RoomSummary.toPerson(): Person {
        val bridge = info.creators.firstNotNullOfOrNull { BRIDGE_BOT.find(it.value)?.groupValues?.get(1) }
        val messenger = bridge?.let { b -> NETWORKS.firstOrNull { it.first == b }?.let { Messenger(it.first, it.second) } } ?: Messenger.Matrix
        return Person(
            key = roomId.value,
            name = info.name ?: roomId.value,
            avatarUrl = info.avatarUrl,
            messenger = messenger,
            roomId = roomId.value,
            detail = if (isPrivate()) null else "Group",
            // The one other person of a private bridged chat.
            participant = info.heroes.map { it.userId.value }.filterNot { ANY_BRIDGE_BOT.containsMatchIn(it) }
                .singleOrNull()
                ?.takeIf { bridge != null && isPrivate() },
        )
    }

    private fun RoomSummary.isPrivate() = info.isDm || info.isDirect || info.joinedMembersCount <= 3

    private fun BridgeContact.toPerson(messenger: Messenger) = Person(
        key = "${messenger.bridge}:$id",
        name = name,
        detail = identifiers.firstOrNull { it != name },
        avatarUrl = avatarUrl,
        messenger = messenger,
        roomId = dmRoomId,
        identifier = identifiers.firstOrNull() ?: id,
        participant = id,
    )
}

/**
 * Whether [name] matches what the user typed, like a messenger's search: every typed word is in the name, also inside a
 * word, whatever the case and the accents, so "ann mull" and "üller" both find "Anna Müller".
 */
fun matchesQuery(name: String, query: String): Boolean {
    val searchableName = name.searchable()
    return query.searchable().split(' ').filter { it.isNotEmpty() }.all { searchableName.contains(it) }
}

private fun String.searchable(): String =
    Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
