/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A bridge's own user, not a person. */
private val BRIDGE_BOT = Regex("^@(?:own[0-9a-f]{10}_)?(?:telegram|whatsapp|signal|instagram|messenger)bot:")

// What the bridges write in the topic of private chats, e.g. "WhatsApp private chat · +4312345678".
private val BRIDGED_DM_TOPIC = Regex("^\\w+ private chat(?: · | with |$)")
private val TOPIC_PHONE = Regex("(?:· |with )\\+(\\d+)")

/** Whether the chat is with one person, who can have others. */
val RoomInfo.isOneToOne: Boolean
    get() = !isSpace && currentUserMembership == CurrentUserMembership.JOINED && when {
        BRIDGED_DM_TOPIC.containsMatchIn(topic.orEmpty()) -> true
        else -> isDm && heroes.none { BRIDGE_BOT.containsMatchIn(it.userId.value) }
    }

internal data class PersonChat(val id: String, val phone: String?)

internal data class StoredPeople(
    /** People put together by hand, by their chats. */
    val people: List<List<String>> = emptyList(),
    /** Pairs of chats that aren't with the same person, whatever their phone numbers say. */
    val separate: List<Pair<String, String>> = emptyList(),
)

/**
 * Which one-to-one chats are with the same person, on several messengers. Those with the same phone number are found by
 * themselves; the user puts others together, or takes chats apart, which wins.
 */
class People internal constructor(
    private val document: AccountDataDocument,
    rooms: Flow<List<RoomSummary>>,
    scope: CoroutineScope,
) {
    private val chats: Flow<List<PersonChat>> = rooms
        .map { summaries ->
            summaries.filter { it.info.isOneToOne }
                // In an order that doesn't change with each message.
                .sortedBy { it.roomId.value }
                .map { PersonChat(it.roomId.value, it.info.phone()) }
        }
        .distinctUntilChanged()

    /** The chats of each chat's person, itself among them, for the people who have several. */
    val groups: StateFlow<Map<RoomId, List<RoomId>>> = combine(chats, document.content) { chats, content ->
        groupChats(chats, content.toStoredPeople()).entries.associate { (id, group) -> RoomId(id) to group.map(::RoomId) }
    }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** The chats with the chat's person, itself among them. */
    fun chatsOf(roomId: RoomId): List<RoomId> = groups.value[roomId] ?: listOf(roomId)

    /** The chat's person has these chats and no others; those it had before are each on their own. Gives a way back. */
    suspend fun setChats(roomId: RoomId, chats: Collection<RoomId>): Result<suspend () -> Result<Unit>> {
        val had = chatsOf(roomId).map { it.value }
        return change { it.withChats(had, now = listOf(roomId.value) + chats.map { chat -> chat.value }) }
    }

    private suspend fun change(edit: (StoredPeople) -> StoredPeople): Result<suspend () -> Result<Unit>> {
        var before = StoredPeople()
        return document.change { content ->
            before = content.toStoredPeople()
            content.with(edit(before))
        }.map { { document.change { it.with(before) } } }
    }
}

/** What's stored once the chats in [now] are with one person, and those of [had] that aren't are with others. */
internal fun StoredPeople.withChats(had: List<String>, now: List<String>): StoredPeople {
    val together = now.distinct()
    val apart = had.filterNot { it in together }
    val changed = (together + apart).toSet()
    return StoredPeople(
        // Chats left since stay out; the rest are told by hand, so a changed phone number doesn't take them apart.
        people = people.filterNot { person -> person.any { it in changed } } + listOf(together).filter { it.size > 1 },
        separate = separate.filterNot { (a, b) -> a in changed && b in changed } +
            apart.flatMapIndexed { i, a -> (together + apart.drop(i + 1)).map { b -> a to b } },
    )
}

private fun RoomInfo.phone(): String? = topic
    ?.takeIf { BRIDGED_DM_TOPIC.containsMatchIn(it) }
    ?.let { TOPIC_PHONE.find(it)?.groupValues?.get(1) }

/** Puts the chats of each person together: first as the user said, then by phone number. */
internal fun groupChats(chats: List<PersonChat>, stored: StoredPeople): Map<String, Set<String>> {
    val groupOf = chats.associateTo(linkedMapOf()) { it.id to linkedSetOf(it.id) }
    fun isApart(a: Set<String>, b: Set<String>) = stored.separate.any { (x, y) -> (x in a && y in b) || (y in a && x in b) }
    fun unite(a: String, b: String, isByHand: Boolean) {
        val into = groupOf.getValue(a)
        val from = groupOf.getValue(b)
        if (into === from || (!isByHand && isApart(into, from))) return
        into += from
        from.forEach { groupOf[it] = into }
    }
    for (person in stored.people) {
        val known = person.filter { it in groupOf }
        known.drop(1).forEach { unite(known.first(), it, isByHand = true) }
    }
    // Each with each, as the first two may be apart while the third belongs to one of them.
    for (samePhone in chats.filter { it.phone != null }.groupBy { it.phone }.values) {
        samePhone.forEachIndexed { i, a -> samePhone.drop(i + 1).forEach { b -> unite(a.id, b.id, isByHand = false) } }
    }
    return groupOf.filterValues { it.size > 1 }
}

private fun JsonObject.toStoredPeople() = StoredPeople(
    people = (get("people") as? JsonArray).orEmpty().map { (it as? JsonObject)?.get("rooms").strings() },
    separate = (get("separate") as? JsonArray).orEmpty().map { it.strings() }.filter { it.size == 2 }.map { (a, b) -> a to b },
)

private fun JsonObject.with(stored: StoredPeople) = JsonObject(
    this + mapOf<String, JsonElement>(
        "people" to JsonArray(stored.people.map { JsonObject(mapOf("rooms" to it.toJson())) }),
        "separate" to JsonArray(stored.separate.map { (a, b) -> listOf(a, b).toJson() }),
    )
)
