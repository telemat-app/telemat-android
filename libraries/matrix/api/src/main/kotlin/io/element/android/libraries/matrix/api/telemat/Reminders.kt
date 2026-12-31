/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * A message the user wants to come back to.
 *
 * @param at when to remind, in ms since the epoch; null for a message that only waits for an answer.
 */
data class Reminder(val eventId: EventId, val roomId: RoomId, val at: Long?, val created: Long) {
    fun isDue(now: Long): Boolean = at != null && at <= now
}

/**
 * @param all the due ones first, then by time, then those without one.
 * @param noAnswer until when each chat's messages need no answer, in ms since the epoch.
 */
data class RemindersState(val all: List<Reminder> = emptyList(), val noAnswer: Map<RoomId, Long> = emptyMap()) {
    fun of(eventId: EventId?): Reminder? = all.find { it.eventId == eventId }

    /** The chats with a message that waits for an answer. */
    val roomsToAnswer: Set<RoomId> = all.filter { it.at == null }.map { it.roomId }.toSet()
}

/**
 * Messages to come back to: at a time, or "to answer", without one. The account data isn't encrypted, so it says which
 * message, never what's in it.
 */
class Reminders internal constructor(
    private val document: AccountDataDocument,
    rooms: Flow<List<RoomSummary>>,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val state: StateFlow<RemindersState> = document.content
        .map { it.toRemindersState() }
        .stateIn(scope, SharingStarted.Eagerly, RemindersState())

    init {
        // In a one-to-one chat, anything written answers the only message that waits there.
        scope.launch {
            combine(state, rooms) { state, summaries -> answered(state, summaries) }
                .distinctUntilChanged()
                .collect { answered -> if (answered.isNotEmpty()) removeAll(answered) }
        }
    }

    /** The reminders from when they're read from the store on, so never empty just for not being there yet. */
    val changes: Flow<RemindersState> = flow {
        document.load()
        emitAll(document.content.map { it.toRemindersState() })
    }

    /** The reminders, once they're read from the store. */
    suspend fun load(): RemindersState = document.load().toRemindersState()

    /** Reminds of a message at a time, or keeps it as "to answer"; one there already is changed. */
    suspend fun set(roomId: RoomId, eventId: EventId, at: Long?): Result<Unit> = changeReminders { reminders ->
        val created = (reminders[eventId.value] as? JsonObject)?.get("created").long() ?: now()
        val reminder = buildMap {
            put("room_id", JsonPrimitive(roomId.value))
            put("created", JsonPrimitive(created))
            if (at != null) put("at", JsonPrimitive(at))
        }
        reminders + (eventId.value to JsonObject(reminder))
    }

    suspend fun remove(eventId: EventId): Result<Unit> = removeAll(listOf(eventId))

    /** Puts a removed one back as it was. */
    suspend fun restore(reminder: Reminder): Result<Unit> = set(reminder.roomId, reminder.eventId, reminder.at)

    private suspend fun removeAll(eventIds: List<EventId>) = changeReminders { it - eventIds.map { id -> id.value }.toSet() }

    /** The user replied to the message, so it no longer waits for that. */
    suspend fun onReply(eventId: EventId) {
        if (load().of(eventId) != null) remove(eventId)
    }

    /** The chats' messages so far need no answer, also those marked. Gives a way back. */
    suspend fun setNoAnswer(roomIds: List<RoomId>): Result<suspend () -> Result<Unit>> {
        val ids = roomIds.map { it.value }.toSet()
        fun isMark(reminder: JsonElement) = reminder is JsonObject && reminder["room_id"].string() in ids && reminder["at"].long() == null
        var before = JsonObject(emptyMap())
        return document.change { content ->
            before = content
            val until = JsonPrimitive(now())
            JsonObject(
                content + mapOf(
                    "no_answer" to JsonObject(content.child("no_answer") + ids.associateWith { until }),
                    "reminders" to JsonObject(content.child("reminders").filterValues { !isMark(it) }),
                )
            )
        }.map {
            {
                document.change { content ->
                    JsonObject(
                        content + mapOf(
                            "no_answer" to JsonObject(content.child("no_answer") - ids + before.child("no_answer").filterKeys { it in ids }),
                            "reminders" to JsonObject(before.child("reminders").filterValues(::isMark) + content.child("reminders")),
                        )
                    )
                }
            }
        }
    }

    /** The user reacted, which answers a chat's messages so far; those marked still wait for words. */
    suspend fun onReaction(roomId: RoomId): Result<Unit> = document.change { content ->
        JsonObject(content + ("no_answer" to JsonObject(content.child("no_answer") + (roomId.value to JsonPrimitive(now())))))
    }

    private suspend fun changeReminders(edit: (Map<String, JsonElement>) -> Map<String, JsonElement>) = document.change { content ->
        JsonObject(content + ("reminders" to JsonObject(edit(content.child("reminders")))))
    }
}

internal fun answered(state: RemindersState, rooms: List<RoomSummary>): List<EventId> {
    val marks = state.all.filter { it.at == null }.groupBy { it.roomId }.filterValues { it.size == 1 }
    if (marks.isEmpty()) return emptyList()
    return rooms.mapNotNull { room ->
        val mark = marks[room.roomId]?.single()
        val latest = room.latestEvent as? LatestEventValue.Remote
        mark?.eventId?.takeIf {
            latest != null && latest.isOwn && latest.timestamp > mark.created && room.info.isOneToOne &&
                (latest.content is MessageContent || latest.content is StickerContent || latest.content is UnableToDecryptContent)
        }
    }
}

private fun JsonObject.child(key: String): Map<String, JsonElement> = (get(key) as? JsonObject).orEmpty()

private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.longOrNull

private fun JsonObject.toRemindersState() = RemindersState(
    all = child("reminders")
        .mapNotNull { (eventId, value) ->
            val reminder = value as? JsonObject ?: return@mapNotNull null
            val roomId = reminder["room_id"].string() ?: return@mapNotNull null
            Reminder(EventId(eventId), RoomId(roomId), at = reminder["at"].long(), created = reminder["created"].long() ?: 0)
        }
        .sortedWith(compareBy({ it.at ?: Long.MAX_VALUE }, { it.created })),
    noAnswer = child("no_answer").mapNotNull { (roomId, until) -> until.long()?.let { RoomId(roomId) to it } }.toMap(),
)

/** The times offered to be reminded at, with their names, soonest first. */
fun reminderPresets(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Long>> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun millis(date: LocalDate, hour: Int) = date.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
    return listOf(
        "In 1 hour" to now + 1.hours.inWholeMilliseconds,
        "This evening" to millis(today, 19),
        "Tomorrow morning" to millis(today.plusDays(1), 9),
        "Next Monday" to millis(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), 9),
    )
        // Monday is tomorrow on a Sunday, and the evening may be here already.
        .filter { it.second > now + 30.minutes.inWholeMilliseconds }
        .distinctBy { it.second }
}
